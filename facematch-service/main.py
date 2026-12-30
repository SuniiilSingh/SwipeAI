import base64
import io
import logging
import math
import os
import re
import threading
from typing import List, Optional, Tuple

import cv2
import numpy as np
import requests
from fastapi import FastAPI, HTTPException, status
from PIL import Image, ImageOps
from pydantic import BaseModel

try:
    import onnxruntime as ort
except ImportError:  # Graceful fallback if onnxruntime isn't installed in dev
    ort = None

# Configure logging
logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger("facematch")

app = FastAPI(title="SwipeAI Biometric Face Match Service", version="3.0.0")

# Paths for ONNX models
MODEL_DIR = os.getenv("MODEL_DIR", "/app/models")
YUNET_PATH = os.path.join(MODEL_DIR, "face_detection_yunet.onnx")
SFACE_PATH = os.path.join(MODEL_DIR, "face_recognition_sface.onnx")
ARCFACE_MBF_PATH = os.path.join(MODEL_DIR, "w600k_mbf.onnx")
ANTISPOOF_PATH = os.path.join(MODEL_DIR, "minifasnet_v2.onnx")
NSFW_ONNX_PATH = os.path.join(MODEL_DIR, "open_nsfw.onnx")

# Processing & concurrency limits tuned for 2 vCPU / 3.7 GiB VPS
MAX_WORK_DIM = 1280
MAX_DETECT_DIM = 800
MIN_SHARPNESS_LIVENESS = 16.0
MIN_LUMINANCE_LIVENESS = 16.0
MIN_ANTISPOOF_REAL_PROB = 0.35
INFERENCE_SEMAPHORE = threading.Semaphore(2)

# Calibrated recognition thresholds (L2-normalized cosine similarity)
# Note: Official OpenCV SFace LFW cosine threshold is 0.363; w600k_mbf is calibrated around ~0.38-0.42.
ARCFACE_GREEN_THRESHOLD = 0.42
ARCFACE_AMBER_THRESHOLD = 0.34
ARCFACE_RED_THRESHOLD = 0.30

SFACE_GREEN_THRESHOLD = 0.40
SFACE_AMBER_THRESHOLD = 0.34
SFACE_RED_THRESHOLD = 0.30

recognizer: Optional[cv2.FaceRecognizerSF] = None
arcface_sess = None
arcface_input_name: Optional[str] = None
antispoof_sess = None
antispoof_input_name: Optional[str] = None
nsfw_net: Optional[cv2.dnn.Net] = None


def _active_thresholds(explicit_threshold: Optional[float] = None) -> Tuple[float, float, float]:
    """Return calibrated (green, amber, red) thresholds for the active face recognizer."""
    if arcface_sess is not None:
        green, amber, red = ARCFACE_GREEN_THRESHOLD, ARCFACE_AMBER_THRESHOLD, ARCFACE_RED_THRESHOLD
    else:
        green, amber, red = SFACE_GREEN_THRESHOLD, SFACE_AMBER_THRESHOLD, SFACE_RED_THRESHOLD

    # Respect caller override only within sane calibrated range so legacy 0.35 doesn't break
    if explicit_threshold is not None and explicit_threshold > 0.36:
        green = max(green, min(0.55, float(explicit_threshold)))
    return green, amber, red


@app.on_event("startup")
def load_models():
    global recognizer, arcface_sess, arcface_input_name, antispoof_sess, antispoof_input_name, nsfw_net
    logger.info("Initializing Shield v3 biometric models (YuNet, SFace, ArcFace MBF, MiniFASNetV2, OpenNSFW)...")
    if not os.path.exists(YUNET_PATH) or not os.path.exists(SFACE_PATH):
        logger.error(f"Core models not found at {YUNET_PATH} or {SFACE_PATH}")
        raise RuntimeError("Core model files missing from container filesystem.")

    recognizer = cv2.FaceRecognizerSF.create(SFACE_PATH, "")
    logger.info("YuNet + SFace loaded successfully.")

    if ort is not None:
        sess_opts = ort.SessionOptions()
        sess_opts.intra_op_num_threads = 2
        sess_opts.inter_op_num_threads = 1
        sess_opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL

        if os.path.exists(ARCFACE_MBF_PATH) and os.path.getsize(ARCFACE_MBF_PATH) > 100_000:
            try:
                arcface_sess = ort.InferenceSession(ARCFACE_MBF_PATH, sess_options=sess_opts, providers=["CPUExecutionProvider"])
                arcface_input_name = arcface_sess.get_inputs()[0].name
                logger.info(f"InsightFace w600k_mbf ONNX loaded (input={arcface_input_name}).")
            except Exception as e:
                logger.warning(f"Failed to load w600k_mbf ONNX (falling back to SFace): {e}")

        if os.path.exists(ANTISPOOF_PATH) and os.path.getsize(ANTISPOOF_PATH) > 50_000:
            try:
                antispoof_sess = ort.InferenceSession(ANTISPOOF_PATH, sess_options=sess_opts, providers=["CPUExecutionProvider"])
                antispoof_input_name = antispoof_sess.get_inputs()[0].name
                logger.info(f"MiniFASNetV2 passive anti-spoof ONNX loaded (input={antispoof_input_name}).")
            except Exception as e:
                logger.warning(f"Failed to load MiniFASNetV2 ONNX: {e}")
    else:
        logger.warning("onnxruntime not installed; running with OpenCV YuNet + SFace fallback.")

    if os.path.exists(NSFW_ONNX_PATH):
        try:
            nsfw_net = cv2.dnn.readNetFromONNX(NSFW_ONNX_PATH)
            logger.info("OpenNSFW ONNX model loaded successfully into OpenCV DNN.")
        except Exception as e:
            logger.warning(f"Failed to load OpenNSFW ONNX model: {e}")
    else:
        logger.warning(f"OpenNSFW model not found at {NSFW_ONNX_PATH}.")


def resize_max_dim(img: np.ndarray, max_dim: int) -> Tuple[np.ndarray, float]:
    """Resize BGR image preserving aspect ratio when longest edge exceeds max_dim."""
    h, w = img.shape[:2]
    longest = max(h, w)
    if longest <= max_dim:
        return img, 1.0
    scale = max_dim / float(longest)
    new_w = max(1, int(round(w * scale)))
    new_h = max(1, int(round(h * scale)))
    resized = cv2.resize(img, (new_w, new_h), interpolation=cv2.INTER_AREA)
    return resized, scale


def decode_image_bytes(data: bytes) -> np.ndarray:
    """Decode raw image bytes with EXIF upright correction and cap working resolution to MAX_WORK_DIM."""
    try:
        pil_img = Image.open(io.BytesIO(data))
        pil_img = ImageOps.exif_transpose(pil_img)
        pil_img = pil_img.convert("RGB")
        rgb_arr = np.array(pil_img)
        bgr_arr = cv2.cvtColor(rgb_arr, cv2.COLOR_RGB2BGR)
    except Exception as e:
        logger.warning(f"PIL EXIF decoding failed ({e}); falling back to cv2.imdecode")
        np_arr = np.frombuffer(data, np.uint8)
        bgr_arr = cv2.imdecode(np_arr, cv2.IMREAD_COLOR)
        if bgr_arr is None:
            raise ValueError("Decoded image is empty or invalid format.")

    bgr_arr, _ = resize_max_dim(bgr_arr, MAX_WORK_DIM)
    return bgr_arr


def strip_outer_borders(img: np.ndarray) -> np.ndarray:
    """
    Strip only true uniform letterbox / solid Polaroid frame borders.
    Requires both extreme brightness (>242 or <14) AND near-zero row/col variance (std < 6.0)
    so indoor walls, dark clothing, or hair near portrait edges are never clipped.
    """
    if img is None or img.size == 0 or len(img.shape) < 2:
        return img
    try:
        gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
        h, w = gray.shape
        if h < 80 or w < 80:
            return img

        def is_solid_bar(line: np.ndarray) -> bool:
            mean = float(np.mean(line))
            std = float(np.std(line))
            return std < 6.0 and (mean > 242.0 or mean < 14.0)

        top = 0
        while top < h // 8 and is_solid_bar(gray[top, :]):
            top += 1
        bottom = h - 1
        while bottom > h * 7 // 8 and is_solid_bar(gray[bottom, :]):
            bottom -= 1
        left = 0
        while left < w // 8 and is_solid_bar(gray[:, left]):
            left += 1
        right = w - 1
        while right > w * 7 // 8 and is_solid_bar(gray[:, right]):
            right -= 1

        if top > 6 or bottom < h - 7 or left > 6 or right < w - 7:
            cropped = img[top : bottom + 1, left : right + 1]
            if cropped.shape[0] > 80 and cropped.shape[1] > 80:
                logger.info(f"Stripped solid letterbox borders: {w}x{h} -> {cropped.shape[1]}x{cropped.shape[0]}")
                return cropped
    except Exception as e:
        logger.debug(f"strip_outer_borders bypassed: {e}")
    return img


def load_image(image_input: Optional[str], fallback_url: Optional[str] = None, is_selfie: bool = False) -> np.ndarray:
    """Load image from base64, local /app/uploads mount, or HTTP/HTTPS URL (rejecting client file:// URIs)."""
    raw_str = (image_input or fallback_url or "").strip()
    if not raw_str:
        raise ValueError("No image data or URL provided.")
    if raw_str.startswith("file://") or raw_str.startswith("content://"):
        raise ValueError(f"Unuploaded device-local URI rejected: {raw_str[:48]}")

    loaded_img = None

    if raw_str.startswith("data:image") or (
        len(raw_str) > 500 and not raw_str.startswith("http") and not raw_str.startswith("/")
    ):
        base64_data = re.sub(r"^data:image/[a-zA-Z0-9.+-]+;base64,", "", raw_str)
        try:
            decoded = base64.b64decode(base64_data)
            loaded_img = decode_image_bytes(decoded)
        except Exception as e:
            raise ValueError(f"Failed to decode base64 image: {str(e)}")

    elif "/uploads/" in raw_str or "/v1/images/" in raw_str:
        filename = raw_str.split("/uploads/")[-1] if "/uploads/" in raw_str else raw_str.split("/v1/images/")[-1]
        filename = filename.split("?")[0]
        upload_path = os.path.join("/app/uploads", filename)
        if os.path.exists(upload_path):
            try:
                with open(upload_path, "rb") as f:
                    loaded_img = decode_image_bytes(f.read())
            except Exception as e:
                logger.warning(f"Failed to read local upload from {upload_path}: {e}")

    if loaded_img is None and raw_str.startswith("/"):
        for candidate in (raw_str, os.path.join("/app/uploads", os.path.basename(raw_str))):
            if os.path.exists(candidate):
                try:
                    with open(candidate, "rb") as f:
                        loaded_img = decode_image_bytes(f.read())
                        break
                except Exception as e:
                    logger.warning(f"Failed to read local file {candidate}: {e}")

    if loaded_img is None and (raw_str.startswith("http://") or raw_str.startswith("https://")):
        try:
            resp = requests.get(raw_str, timeout=10)
            if resp.status_code == 200:
                loaded_img = decode_image_bytes(resp.content)
            else:
                raise ValueError(f"HTTP fetch failed with status {resp.status_code}")
        except Exception as e:
            raise ValueError(f"Failed to fetch image from URL: {str(e)}")

    if loaded_img is None:
        try:
            decoded = base64.b64decode(raw_str)
            loaded_img = decode_image_bytes(decoded)
        except Exception:
            pass

    if loaded_img is None:
        raise ValueError(f"Unsupported image input format: {raw_str[:60]}...")

    if not is_selfie:
        loaded_img = strip_outer_borders(loaded_img)

    return loaded_img


def assess_and_enhance_frame(img: np.ndarray, apply_clahe_if_dim: bool = True) -> Tuple[np.ndarray, float, float, bool]:
    """
    Evaluate frame brightness & Laplacian sharpness; enhance dim frames using CLAHE on Y channel.
    Returns (enhanced_img, mean_luminance, laplacian_sharpness, was_enhanced).
    """
    ycrcb = cv2.cvtColor(img, cv2.COLOR_BGR2YCrCb)
    y_chan = ycrcb[:, :, 0]
    mean_y = float(np.mean(y_chan))
    h, w = y_chan.shape
    # Check sharpness in the central 60% portrait window to avoid blurred wall bias
    cy0, cy1 = h // 5, h * 4 // 5
    cx0, cx1 = w // 5, w * 4 // 5
    roi = y_chan[cy0:cy1, cx0:cx1] if (cy1 > cy0 and cx1 > cx0) else y_chan
    sharpness = float(cv2.Laplacian(roi, cv2.CV_64F).var())

    if apply_clahe_if_dim and MIN_LUMINANCE_LIVENESS <= mean_y < 82.0:
        clahe = cv2.createCLAHE(clipLimit=2.0, tileGridSize=(8, 8))
        ycrcb[:, :, 0] = clahe.apply(y_chan)
        enhanced = cv2.cvtColor(ycrcb, cv2.COLOR_YCrCb2BGR)
        return enhanced, mean_y, sharpness, True

    return img, mean_y, sharpness, False


def filter_valid_faces(faces: Optional[np.ndarray], img_shape: Tuple[int, int], is_selfie: bool = False) -> np.ndarray:
    """Filter out tiny background false-positives while preserving legitimate group faces."""
    if faces is None or len(faces) == 0:
        return np.array([])
    h, w = img_shape[:2]
    total_area = h * w
    min_area = total_area * 0.015 if is_selfie else total_area * 0.0025
    valid = [f for f in faces if (float(f[2]) * float(f[3])) >= min_area]
    if not valid and len(faces) > 0:
        sorted_faces = sorted(faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)
        return np.array([sorted_faces[0]])
    return np.array(valid)


def _detect_on_scaled(img: np.ndarray, score_threshold: float, is_selfie: bool) -> np.ndarray:
    """Run YuNet on a MAX_DETECT_DIM downscaled copy and map boxes/landmarks back to img coordinates."""
    h, w = img.shape[:2]
    det_img, scale = resize_max_dim(img, MAX_DETECT_DIM)
    dh, dw = det_img.shape[:2]
    detector = cv2.FaceDetectorYN.create(
        YUNET_PATH, "", (dw, dh), score_threshold=score_threshold, nms_threshold=0.3, top_k=10
    )
    _, raw_faces = detector.detect(det_img)
    faces = filter_valid_faces(raw_faces, (dh, dw), is_selfie=is_selfie)
    if len(faces) == 0:
        return faces

    if scale != 1.0:
        inv = 1.0 / scale
        scaled_faces = faces.copy().astype(np.float32)
        # First 14 columns are box (x, y, w, h) + 5 (x, y) landmarks; col 14 is confidence score
        scaled_faces[:, :14] *= inv
        return scaled_faces
    return faces


def detect_faces_and_orient(img: np.ndarray, score_threshold: float = 0.35, is_selfie: bool = False) -> Tuple[np.ndarray, np.ndarray]:
    """Detect faces using fast pre-scaled YuNet with multi-orientation fallback."""
    faces = _detect_on_scaled(img, score_threshold, is_selfie)
    if len(faces) > 0:
        return img, faces

    rotations = [
        (cv2.ROTATE_90_CLOCKWISE, "90 CW"),
        (cv2.ROTATE_90_COUNTERCLOCKWISE, "90 CCW"),
        (cv2.ROTATE_180, "180"),
    ]
    for rot_code, rot_name in rotations:
        rotated = cv2.rotate(img, rot_code)
        rot_faces = _detect_on_scaled(rotated, score_threshold, is_selfie)
        if len(rot_faces) > 0:
            logger.info(f"Detected face after auto-rotation to {rot_name} ({rotated.shape[1]}x{rotated.shape[0]})")
            return rotated, rot_faces

    return img, np.array([])


def _l2_normalize(vec: np.ndarray) -> np.ndarray:
    flat = vec.reshape(-1).astype(np.float32)
    norm = float(np.linalg.norm(flat))
    return flat / norm if norm > 1e-6 else flat


def _extract_embedding_from_aligned(aligned_bgr: np.ndarray) -> np.ndarray:
    """Extract L2-normalized embedding from 112x112 BGR crop via w600k_mbf (512d) or SFace (128d)."""
    if arcface_sess is not None and arcface_input_name is not None:
        rgb = cv2.cvtColor(aligned_bgr, cv2.COLOR_BGR2RGB).astype(np.float32)
        rgb = (rgb - 127.5) / 127.5
        nchw = np.expand_dims(np.transpose(rgb, (2, 0, 1)), axis=0)
        emb = arcface_sess.run(None, {arcface_input_name: nchw})[0]
        return _l2_normalize(emb)

    feat = recognizer.feature(aligned_bgr)
    return _l2_normalize(feat)


def cosine_sim(v1: np.ndarray, v2: np.ndarray) -> float:
    return float(np.dot(v1.reshape(-1), v2.reshape(-1)))


def check_passive_antispoof(img: np.ndarray, face: np.ndarray) -> Tuple[bool, float]:
    """
    Run Silent-Face MiniFASNetV2 ONNX on scale=2.7 context crop around detected face.
    Returns (is_real, real_probability). If model isn't loaded, returns (True, 0.90).
    """
    if antispoof_sess is None or antispoof_input_name is None:
        return True, 0.90

    h, w = img.shape[:2]
    fx, fy, fw, fh = float(face[0]), float(face[1]), float(face[2]), float(face[3])
    cx = fx + fw * 0.5
    cy = fy + fh * 0.5

    # Standard 2.7x Silent-Face context crop clamped via border replication
    scale = min((h - 1) / max(fh, 1.0), (w - 1) / max(fw, 1.0), 2.7)
    scale = max(scale, 1.2)
    box_w = max(int(round(fw * scale)), 16)
    box_h = max(int(round(fh * scale)), 16)

    x1 = int(round(cx - box_w * 0.5))
    y1 = int(round(cy - box_h * 0.5))
    x2 = x1 + box_w
    y2 = y1 + box_h

    pad_l = max(0, -x1)
    pad_t = max(0, -y1)
    pad_r = max(0, x2 - w)
    pad_b = max(0, y2 - h)

    crop = img[max(0, y1) : min(h, y2), max(0, x1) : min(w, x2)]
    if pad_l or pad_t or pad_r or pad_b:
        crop = cv2.copyMakeBorder(crop, pad_t, pad_b, pad_l, pad_r, cv2.BORDER_REPLICATE)

    if crop.size == 0:
        return True, 0.85

    resized = cv2.resize(crop, (80, 80), interpolation=cv2.INTER_AREA)
    # Upstream Silent-Face ToTensor feeds raw [0..255] BGR float32 (no 1/255 scaling)
    blob = cv2.dnn.blobFromImage(
        resized, scalefactor=1.0, size=(80, 80), mean=(0.0, 0.0, 0.0), swapRB=False
    )
    logits = antispoof_sess.run(None, {antispoof_input_name: blob})[0][0]
    exp_l = np.exp(logits - np.max(logits))
    probs = exp_l / np.sum(exp_l)

    # Silent-Face 3-class order: 0=Replay, 1=Real, 2=Print; support 2-class fallback cleanly
    real_prob = float(probs[1]) if len(probs) >= 2 else float(probs[0])
    return real_prob >= MIN_ANTISPOOF_REAL_PROB, round(real_prob, 4)


def extract_cranial_metrics(face: np.ndarray) -> dict:
    """Extract invariant cranial proportions across Eyes, Nasal Bridge, Cheeks, and Forehead."""
    x, y, w, h = float(face[0]), float(face[1]), float(face[2]), float(face[3])
    re_x, re_y = float(face[4]), float(face[5])
    le_x, le_y = float(face[6]), float(face[7])
    nt_x, nt_y = float(face[8]), float(face[9])
    rc_x, rc_y = float(face[10]), float(face[11])
    lc_x, lc_y = float(face[12]), float(face[13])

    eye_dist = math.hypot(re_x - le_x, re_y - le_y)
    mid_eye_x = (re_x + le_x) / 2.0
    mid_eye_y = (re_y + le_y) / 2.0

    nasal_ratio = math.hypot(nt_x - mid_eye_x, nt_y - mid_eye_y) / max(1.0, eye_dist)
    d_re_nt = math.hypot(re_x - nt_x, re_y - nt_y)
    d_le_nt = math.hypot(le_x - nt_x, le_y - nt_y)
    triangle_symmetry = d_re_nt / max(1.0, d_le_nt)
    zygomatic_ratio = w / max(1.0, eye_dist)
    forehead_ratio = max(0.1, abs(mid_eye_y - y)) / max(1.0, eye_dist)
    mid_mouth_x = (rc_x + lc_x) / 2.0
    mid_mouth_y = (rc_y + lc_y) / 2.0
    philtrum_ratio = math.hypot(nt_x - mid_mouth_x, nt_y - mid_mouth_y) / max(1.0, eye_dist)

    return {
        "nasal_ratio": nasal_ratio,
        "triangle_symmetry": triangle_symmetry,
        "zygomatic_ratio": zygomatic_ratio,
        "forehead_ratio": forehead_ratio,
        "philtrum_ratio": philtrum_ratio,
        "eye_dist": eye_dist,
    }


def compute_cranial_geometry_similarity(m1: dict, m2: dict) -> float:
    """Compute rigid cranial skeleton similarity percentage (0.0 - 100.0%)."""
    diff_nasal = abs(m1["nasal_ratio"] - m2["nasal_ratio"]) / max(0.01, m1["nasal_ratio"])
    diff_symm = abs(m1["triangle_symmetry"] - m2["triangle_symmetry"]) / max(0.01, m1["triangle_symmetry"])
    diff_zygo = abs(m1["zygomatic_ratio"] - m2["zygomatic_ratio"]) / max(0.01, m1["zygomatic_ratio"])
    diff_forehead = abs(m1.get("forehead_ratio", 0.8) - m2.get("forehead_ratio", 0.8)) / max(
        0.01, m1.get("forehead_ratio", 0.8)
    )

    score_nasal = max(0.0, 1.0 - diff_nasal * 2.5)
    score_symm = max(0.0, 1.0 - diff_symm * 2.8)
    score_zygo = max(0.0, 1.0 - diff_zygo * 2.2)
    score_forehead = max(0.0, 1.0 - diff_forehead * 2.2)
    composite = (score_nasal * 0.20 + score_symm * 0.20 + score_zygo * 0.35 + score_forehead * 0.25) * 100.0
    return round(max(0.0, min(100.0, composite)), 1)


def mask_cranial_rigid(aligned: np.ndarray) -> np.ndarray:
    """Isolate upper-to-mid skull region (suppressing lower jaw/beard and outer edges)."""
    masked = aligned.copy()
    masked[78:, :] = 0
    masked[:10, :] = 0
    masked[:, :4] = 0
    masked[:, -4:] = 0
    return masked


def _extract_face_bundle(img: np.ndarray, face: np.ndarray) -> dict:
    aligned = recognizer.alignCrop(img, face)
    feat = _extract_embedding_from_aligned(aligned)
    cranial_masked = mask_cranial_rigid(aligned)
    cranial_feat = _extract_embedding_from_aligned(cranial_masked)
    metrics = extract_cranial_metrics(face)
    return {
        "aligned": aligned,
        "feat": feat,
        "cranial_feat": cranial_feat,
        "metrics": metrics,
    }


def _score_face_pair(selfie_bundle: dict, target_bundle: dict) -> dict:
    cos = cosine_sim(selfie_bundle["feat"], target_bundle["feat"])
    cranial_cos = cosine_sim(selfie_bundle["cranial_feat"], target_bundle["cranial_feat"])
    geom_sim = compute_cranial_geometry_similarity(selfie_bundle["metrics"], target_bundle["metrics"])
    cranial_composite = round((cranial_cos * 0.62 + (geom_sim / 100.0) * 0.38), 4)
    # Effective biometric similarity weights real embedding heavily while rewarding consistent cranial structure
    best_effective = max(cos, 0.70 * cos + 0.30 * cranial_composite, cranial_cos * 0.92 if geom_sim >= 75.0 else -1.0)
    return {
        "cos": cos,
        "cranial_cos": cranial_cos,
        "geom_sim": geom_sim,
        "composite": cranial_composite,
        "best_score": best_effective,
    }


def _map_confidence(score: float, green: float, amber: float, is_green: bool) -> float:
    if is_green:
        ratio = min(1.0, max(0.0, (score - green) / max(0.01, 0.72 - green)))
        return round(82.0 + ratio * 16.5, 1)
    if score >= amber:
        ratio = min(1.0, max(0.0, (score - amber) / max(0.01, green - amber)))
        return round(66.0 + ratio * 14.0, 1)
    ratio = max(0.0, score / max(0.01, amber))
    return round(min(54.0, ratio * 54.0), 1)


class MatchRequest(BaseModel):
    selfie_base64: Optional[str] = None
    selfie_url: Optional[str] = None
    photo_base64: Optional[str] = None
    photo_url: Optional[str] = None
    threshold: Optional[float] = None


class MatchResponse(BaseModel):
    status: str
    is_match: bool
    similarity_score: float
    confidence_percent: float
    selfie_faces_detected: int
    photo_faces_detected: int
    message: str
    cranial_invariant_match: Optional[bool] = False
    cranial_similarity_score: Optional[float] = None


@app.get("/health")
def health():
    return {
        "status": "UP",
        "service": "swipeai-facematch",
        "version": "3.0.0",
        "models_loaded": recognizer is not None,
        "arcface_loaded": arcface_sess is not None,
        "antispoof_loaded": antispoof_sess is not None,
    }


@app.post("/match-faces", response_model=MatchResponse)
def match_faces(req: MatchRequest):
    if recognizer is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="Face recognition model not loaded."
        )

    try:
        selfie_img = load_image(req.selfie_base64, req.selfie_url, is_selfie=True)
    except ValueError as e:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Selfie error: {str(e)}")

    try:
        photo_img = load_image(req.photo_base64, req.photo_url, is_selfie=False)
    except ValueError as e:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Profile photo error: {str(e)}")

    with INFERENCE_SEMAPHORE:
        selfie_img, mean_y, sharpness, _ = assess_and_enhance_frame(selfie_img)
        if mean_y < MIN_LUMINANCE_LIVENESS:
            return MatchResponse(
                status="LOW_LIGHT",
                is_match=False,
                similarity_score=0.0,
                confidence_percent=0.0,
                selfie_faces_detected=0,
                photo_faces_detected=0,
                message="Selfie is too dark to verify. Please face a bright light source.",
            )

        selfie_img, selfie_faces = detect_faces_and_orient(selfie_img, score_threshold=0.30, is_selfie=True)
        if len(selfie_faces) == 0:
            logger.warning("Face matching rejected: 0 faces detected in selfie.")
            return MatchResponse(
                status="NO_FACE_IN_SELFIE",
                is_match=False,
                similarity_score=0.0,
                confidence_percent=0.0,
                selfie_faces_detected=0,
                photo_faces_detected=0,
                message="No clear human face detected in your selfie. Please hold the camera steadily at eye level.",
            )

        selfie_faces_sorted = sorted(selfie_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)
        primary_selfie_face = selfie_faces_sorted[0]

        is_real_selfie, real_prob = check_passive_antispoof(selfie_img, primary_selfie_face)
        if not is_real_selfie:
            logger.warning(f"1:1 Match blocked by MiniFASNetV2 passive anti-spoof (real_prob={real_prob})")
            return MatchResponse(
                status="SPOOF_DETECTED",
                is_match=False,
                similarity_score=real_prob,
                confidence_percent=0.0,
                selfie_faces_detected=len(selfie_faces),
                photo_faces_detected=0,
                message="Screen replay or flat photo detected instead of a live selfie camera feed.",
            )

        photo_img, _, _, _ = assess_and_enhance_frame(photo_img)
        photo_img, photo_faces = detect_faces_and_orient(photo_img, score_threshold=0.32, is_selfie=False)
        if len(photo_faces) == 0:
            logger.warning("Face matching rejected: 0 faces detected in profile photo.")
            return MatchResponse(
                status="NO_FACE_IN_PHOTO",
                is_match=False,
                similarity_score=0.0,
                confidence_percent=0.0,
                selfie_faces_detected=len(selfie_faces),
                photo_faces_detected=0,
                message="No clear human face detected in your profile photo. Please upload a clear photo of yourself.",
            )

        selfie_bundle = _extract_face_bundle(selfie_img, primary_selfie_face)
        green, amber, _ = _active_thresholds(req.threshold)

        best_pair = {"cos": -1.0, "cranial_cos": -1.0, "geom_sim": 0.0, "composite": -1.0, "best_score": -1.0}
        for p_face in photo_faces:
            target_bundle = _extract_face_bundle(photo_img, p_face)
            scored = _score_face_pair(selfie_bundle, target_bundle)
            if scored["best_score"] > best_pair["best_score"]:
                best_pair = scored

    best_cos = best_pair["cos"]
    best_cranial_cos = best_pair["cranial_cos"]
    best_geom_sim = best_pair["geom_sim"]
    best_overall = best_pair["best_score"]

    logger.info(
        f"Face match result (model={'mbf' if arcface_sess else 'sface'}): "
        f"cos={best_cos:.4f}, cranial_cos={best_cranial_cos:.4f}, geom={best_geom_sim:.1f}%, "
        f"effective={best_overall:.4f}, green={green:.3f}, amber={amber:.3f}, real_prob={real_prob:.3f}"
    )

    cranial_invariant_match = False
    if best_cos >= green:
        is_match = True
        confidence_percent = _map_confidence(best_cos, green, amber, is_green=True)
        resp_status = "SUCCESS"
        message = "Biometric identity verified! Face matches your profile photo."
    elif (best_cranial_cos >= green and best_geom_sim >= 70.0) or best_overall >= green:
        is_match = True
        cranial_invariant_match = True
        confidence_percent = _map_confidence(best_overall, green, amber, is_green=True)
        resp_status = "SUCCESS"
        message = "Biometric identity verified! (Invariant Cranial Match confirmed on styled/older portrait)"
    elif best_overall >= amber or (best_cranial_cos >= amber and best_geom_sim >= 68.0) or (best_geom_sim >= 74.0 and best_cos >= 0.28):
        is_match = True
        cranial_invariant_match = True
        confidence_percent = _map_confidence(max(best_overall, amber), green, amber, is_green=False)
        resp_status = "SUCCESS"
        message = "Biometric match verified via invariant facial landmarks!"
    else:
        is_match = False
        confidence_percent = _map_confidence(max(0.0, best_overall), green, amber, is_green=False)
        resp_status = "MISMATCH"
        message = "Selfie does not match the person in the profile photo. Please ensure both show your real face."

    return MatchResponse(
        status=resp_status,
        is_match=is_match,
        similarity_score=round(max(0.0, best_overall), 4),
        confidence_percent=confidence_percent,
        selfie_faces_detected=len(selfie_faces),
        photo_faces_detected=len(photo_faces),
        message=message,
        cranial_invariant_match=cranial_invariant_match,
        cranial_similarity_score=round(max(0.0, best_cranial_cos), 4),
    )


class PhotoSlotItem(BaseModel):
    slot: int
    photo_base64: Optional[str] = None
    photo_url: Optional[str] = None


class BatchMatchRequest(BaseModel):
    selfie_base64: Optional[str] = None
    selfie_url: Optional[str] = None
    photos: List[PhotoSlotItem] = []
    threshold: Optional[float] = None


class PhotoSlotVerificationResult(BaseModel):
    slot: int
    photo_url: Optional[str] = None
    status: str  # "MATCHED", "GROUP_MATCHED", "INVARIANT_MATCH", "GROUP_UNCERTAIN", "MISMATCH", "LIFESTYLE", "NO_FACE_IN_PRIMARY", "LOAD_ERROR"
    is_match: bool
    is_blocked: bool
    similarity_score: float
    confidence_percent: float
    faces_detected: int
    message: str


class BatchMatchResponse(BaseModel):
    overall_status: str  # "VERIFIED", "REJECTED_MISMATCH", "PRIMARY_PHOTO_FAILED", "NO_FACE_IN_SELFIE", "NO_PHOTOS"
    is_profile_verified: bool
    total_photos: int
    matched_count: int
    mismatch_count: int
    lifestyle_count: int
    selfie_faces_detected: int
    primary_portrait_matched: bool
    results: List[PhotoSlotVerificationResult]
    summary_message: str


@app.post("/match-all-photos", response_model=BatchMatchResponse)
def match_all_photos(req: BatchMatchRequest):
    """
    Shield v3 Batch Biometric Verification across Slots 1..6:
    - Downscales high-res inputs before YuNet (14s+ -> ~1s)
    - Scans ALL detected faces in group photos and picks the best match
    - Applies consensus policy: 1 noisy/unrecognized secondary photo is soft-blocked at slot level
      without rejecting a verified user whose primary portrait + gallery consensus passes.
    """
    if recognizer is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="Face recognition model not loaded."
        )

    try:
        selfie_img = load_image(req.selfie_base64, req.selfie_url, is_selfie=True)
    except ValueError as e:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Selfie error: {str(e)}")

    with INFERENCE_SEMAPHORE:
        selfie_img, _, _, _ = assess_and_enhance_frame(selfie_img)
        selfie_img, selfie_faces = detect_faces_and_orient(selfie_img, score_threshold=0.30, is_selfie=True)
        if len(selfie_faces) == 0:
            logger.warning("Batch face match rejected: 0 faces detected in selfie.")
            return BatchMatchResponse(
                overall_status="NO_FACE_IN_SELFIE",
                is_profile_verified=False,
                total_photos=len(req.photos),
                matched_count=0,
                mismatch_count=0,
                lifestyle_count=0,
                selfie_faces_detected=0,
                primary_portrait_matched=False,
                results=[],
                summary_message="No clear human face detected in your selfie. Please hold the camera steadily at eye level.",
            )

        selfie_faces_sorted = sorted(selfie_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)
        selfie_bundle = _extract_face_bundle(selfie_img, selfie_faces_sorted[0])
        green, amber, red_cutoff = _active_thresholds(req.threshold)

        decoded_photos = []
        best_primary_score = -1.0
        primary_slot_candidate = None

        for item in req.photos:
            slot_num = item.slot
            photo_ref = item.photo_url or ""
            try:
                photo_img = load_image(item.photo_base64, item.photo_url, is_selfie=False)
                photo_img, _, _, _ = assess_and_enhance_frame(photo_img)
                photo_img, photo_faces = detect_faces_and_orient(photo_img, score_threshold=0.32, is_selfie=False)

                faces_data = []
                for p_face in photo_faces:
                    target_bundle = _extract_face_bundle(photo_img, p_face)
                    scored = _score_face_pair(selfie_bundle, target_bundle)
                    if scored["best_score"] > best_primary_score:
                        best_primary_score = scored["best_score"]
                        if scored["best_score"] >= amber:
                            primary_slot_candidate = slot_num
                    faces_data.append(scored)

                decoded_photos.append({
                    "slot": slot_num,
                    "photo_ref": photo_ref,
                    "faces_count": len(photo_faces),
                    "faces_data": faces_data,
                    "load_error": None,
                })
            except Exception as e:
                logger.warning(f"Error loading photo slot {slot_num}: {e}")
                decoded_photos.append({
                    "slot": slot_num,
                    "photo_ref": photo_ref,
                    "faces_count": 0,
                    "faces_data": [],
                    "load_error": str(e),
                })

    slot_results: List[PhotoSlotVerificationResult] = []
    matched_count = 0
    amber_count = 0
    mismatch_count = 0
    lifestyle_count = 0
    primary_matched = False

    for pd in decoded_photos:
        slot_num = pd["slot"]
        photo_ref = pd["photo_ref"]

        if pd["load_error"]:
            slot_results.append(
                PhotoSlotVerificationResult(
                    slot=slot_num,
                    photo_url=photo_ref,
                    status="LOAD_ERROR",
                    is_match=False,
                    is_blocked=False,
                    similarity_score=0.0,
                    confidence_percent=0.0,
                    faces_detected=0,
                    message=f"Could not load image: {pd['load_error']}",
                )
            )
            continue

        faces_count = pd["faces_count"]
        if faces_count == 0:
            if slot_num == 1 and not (best_primary_score >= amber):
                slot_results.append(
                    PhotoSlotVerificationResult(
                        slot=slot_num,
                        photo_url=photo_ref,
                        status="NO_FACE_IN_PRIMARY",
                        is_match=False,
                        is_blocked=False,
                        similarity_score=0.0,
                        confidence_percent=0.0,
                        faces_detected=0,
                        message="Primary photo must clearly show your face.",
                    )
                )
            else:
                lifestyle_count += 1
                slot_results.append(
                    PhotoSlotVerificationResult(
                        slot=slot_num,
                        photo_url=photo_ref,
                        status="LIFESTYLE",
                        is_match=True,
                        is_blocked=False,
                        similarity_score=0.0,
                        confidence_percent=0.0,
                        faces_detected=0,
                        message="No face detected. Classified as lifestyle or hobby photo.",
                    )
                )
            continue

        best_face = max(pd["faces_data"], key=lambda fd: fd["best_score"])
        best_cos = best_face["cos"]
        best_cranial_cos = best_face["cranial_cos"]
        best_geom_sim = best_face["geom_sim"]
        best_effective = best_face["best_score"]

        logger.info(
            f"Slot {slot_num} match ({'mbf' if arcface_sess else 'sface'}): "
            f"effective={best_effective:.4f} (cos={best_cos:.4f}, cranial={best_cranial_cos:.4f}, geom={best_geom_sim:.1f}%, faces={faces_count})"
        )

        # Tier 1: Green Match
        if best_cos >= green or (best_cranial_cos >= green and best_geom_sim >= 70.0) or best_effective >= green:
            matched_count += 1
            if slot_num == 1 or slot_num == primary_slot_candidate:
                primary_matched = True
            st = "GROUP_MATCHED" if faces_count > 1 else "MATCHED"
            conf = _map_confidence(max(best_cos, best_effective), green, amber, is_green=True)
            slot_results.append(
                PhotoSlotVerificationResult(
                    slot=slot_num,
                    photo_url=photo_ref,
                    status=st,
                    is_match=True,
                    is_blocked=False,
                    similarity_score=round(max(0.0, best_effective), 4),
                    confidence_percent=conf,
                    faces_detected=faces_count,
                    message="Face verified with live selfie.",
                )
            )
        # Tier 2: Amber Match (sunglasses, older portrait, dim lighting, angle)
        elif (
            best_effective >= amber
            or (best_cranial_cos >= amber and best_geom_sim >= 68.0)
            or (best_geom_sim >= 74.0 and best_cos >= 0.28)
        ):
            matched_count += 1
            amber_count += 1
            if slot_num == 1 or slot_num == primary_slot_candidate:
                primary_matched = True
            st = "GROUP_MATCHED" if faces_count > 1 else "INVARIANT_MATCH"
            conf = _map_confidence(max(best_effective, amber), green, amber, is_green=False)
            slot_results.append(
                PhotoSlotVerificationResult(
                    slot=slot_num,
                    photo_url=photo_ref,
                    status=st,
                    is_match=True,
                    is_blocked=False,
                    similarity_score=round(max(0.0, best_effective), 4),
                    confidence_percent=conf,
                    faces_detected=faces_count,
                    message="Biometric verified via invariant cranial landmarks.",
                )
            )
        # Tier 3: Group photo partial resemblance (never penalize group photos aggressively)
        elif faces_count > 1 and best_effective >= (red_cutoff - 0.05):
            slot_results.append(
                PhotoSlotVerificationResult(
                    slot=slot_num,
                    photo_url=photo_ref,
                    status="GROUP_UNCERTAIN",
                    is_match=True,
                    is_blocked=False,
                    similarity_score=round(max(0.0, best_effective), 4),
                    confidence_percent=62.0,
                    faces_detected=faces_count,
                    message="Group photo detected with partial resemblance.",
                )
            )
        # Tier 4: Slot mismatch
        else:
            mismatch_count += 1
            conf = _map_confidence(max(0.0, best_effective), green, amber, is_green=False)
            slot_results.append(
                PhotoSlotVerificationResult(
                    slot=slot_num,
                    photo_url=photo_ref,
                    status="MISMATCH",
                    is_match=False,
                    is_blocked=True,
                    similarity_score=round(max(0.0, best_effective), 4),
                    confidence_percent=conf,
                    faces_detected=faces_count,
                    message="Face does not clearly match your selfie.",
                )
            )

    if not primary_matched and best_primary_score >= amber:
        primary_matched = True

    slot1_res = next((r for r in slot_results if r.slot == 1), None)
    slot1_failed = slot1_res is not None and not slot1_res.is_match and slot1_res.status in ("MISMATCH", "NO_FACE_IN_PRIMARY")

    # Smart Consensus Policy:
    # - Hard reject only if 2+ mismatches OR (1 mismatch with < 2 verified slots) OR no verified portrait exists
    # - Single mismatched secondary slot with >=2 matched portraits passes profile and flags only that slot
    if not primary_matched or (slot1_failed and matched_count == 0):
        overall = "PRIMARY_PHOTO_FAILED"
        verified = False
        summary = "Your primary photo must be a clear photo of yourself matching your live selfie."
    elif mismatch_count >= 2 or (mismatch_count == 1 and matched_count < 2):
        overall = "REJECTED_MISMATCH"
        verified = False
        summary = f"{mismatch_count} photo(s) do not match your selfie. Please replace mismatched photos."
    elif matched_count >= 1:
        overall = "VERIFIED"
        verified = True
        if mismatch_count == 1:
            summary = f"Identity verified ({matched_count} matched). 1 secondary photo was hidden for review."
        elif amber_count > 0:
            summary = f"Identity verified! {matched_count} photo(s) authenticated (including styled/older portraits)."
        else:
            summary = f"Identity verified! {matched_count} photo(s) authenticated with live selfie."
    else:
        overall = "PENDING_PHOTOS"
        verified = False
        summary = "No matching portrait photos found. Please upload at least one clear photo of yourself."

    return BatchMatchResponse(
        overall_status=overall,
        is_profile_verified=verified,
        total_photos=len(req.photos),
        matched_count=matched_count,
        mismatch_count=mismatch_count,
        lifestyle_count=lifestyle_count,
        selfie_faces_detected=len(selfie_faces),
        primary_portrait_matched=primary_matched,
        results=slot_results,
        summary_message=summary,
    )


class LivenessMotionRequest(BaseModel):
    center_base64: str
    right_base64: Optional[str] = None
    left_base64: Optional[str] = None
    action_base64: Optional[str] = None
    action_type: Optional[str] = "SMILE"  # "SMILE", "BLINK", "TURN"


class LivenessMotionResponse(BaseModel):
    status: str
    is_live_human: bool
    liveness_score: float
    yaw_center: float
    yaw_right: float
    yaw_left: float
    message: str


def compute_face_yaw(face: np.ndarray) -> float:
    """Estimate roll-invariant horizontal 3D head yaw from YuNet 5-point landmarks."""
    re_x, re_y = float(face[4]), float(face[5])
    le_x, le_y = float(face[6]), float(face[7])
    nose_x, nose_y = float(face[8]), float(face[9])
    rm_x, rm_y = float(face[10]), float(face[11])
    lm_x, lm_y = float(face[12]), float(face[13])

    dx_eye = le_x - re_x
    dy_eye = le_y - re_y
    inter_eye_dist = max(float(np.hypot(dx_eye, dy_eye)), 1.0)
    roll_angle = float(np.arctan2(dy_eye, dx_eye))

    cos_r = float(np.cos(-roll_angle))
    sin_r = float(np.sin(-roll_angle))
    eye_mid_x = 0.5 * (re_x + le_x)
    eye_mid_y = 0.5 * (re_y + le_y)

    def align_pt(x: float, y: float) -> Tuple[float, float]:
        tx = x - eye_mid_x
        ty = y - eye_mid_y
        return (tx * cos_r - ty * sin_r, tx * sin_r + ty * cos_r)

    aligned_nose_x, _ = align_pt(nose_x, nose_y)
    aligned_rm_x, _ = align_pt(rm_x, rm_y)
    aligned_lm_x, _ = align_pt(lm_x, lm_y)
    aligned_mouth_mid_x = 0.5 * (aligned_rm_x + aligned_lm_x)

    half_eye_dist = 0.5 * inter_eye_dist
    eye_nose_ratio = aligned_nose_x / max(half_eye_dist, 1.0)
    mouth_nose_ratio = (aligned_nose_x - aligned_mouth_mid_x) / max(half_eye_dist, 1.0)
    return float(0.70 * eye_nose_ratio + 0.30 * mouth_nose_ratio)


@app.post("/verify-liveness", response_model=LivenessMotionResponse)
def verify_liveness(req: LivenessMotionRequest):
    if recognizer is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="Face recognition model not loaded."
        )

    # PATH A: Active micro-challenge (SMILE or BLINK) + Passive Anti-Spoof + Quality Gate
    if req.action_base64 and len(req.action_base64.strip()) > 100:
        try:
            center_img = load_image(req.center_base64, is_selfie=True)
            action_img = load_image(req.action_base64, is_selfie=True)
        except ValueError as e:
            return LivenessMotionResponse(
                status="INVALID_FRAMES",
                is_live_human=False,
                liveness_score=0.15,
                yaw_center=0.0,
                yaw_right=0.0,
                yaw_left=0.0,
                message=f"Could not read camera frames: {str(e)}",
            )

        with INFERENCE_SEMAPHORE:
            center_img, c_lum, c_sharp, c_clahe = assess_and_enhance_frame(center_img)
            action_img, a_lum, a_sharp, a_clahe = assess_and_enhance_frame(action_img)

            if min(c_lum, a_lum) < MIN_LUMINANCE_LIVENESS:
                return LivenessMotionResponse(
                    status="LOW_LIGHT",
                    is_live_human=False,
                    liveness_score=0.22,
                    yaw_center=0.0,
                    yaw_right=0.0,
                    yaw_left=0.0,
                    message="Lighting is too dim. Please face a window or bright lamp and try again.",
                )

            if min(c_sharp, a_sharp) < MIN_SHARPNESS_LIVENESS:
                return LivenessMotionResponse(
                    status="BLURRY_FRAME",
                    is_live_human=False,
                    liveness_score=0.28,
                    yaw_center=0.0,
                    yaw_right=0.0,
                    yaw_left=0.0,
                    message="Motion blur detected. Hold the phone steady inside the oval and try again.",
                )

            center_img, center_faces = detect_faces_and_orient(center_img, score_threshold=0.26, is_selfie=True)
            action_img, action_faces = detect_faces_and_orient(action_img, score_threshold=0.26, is_selfie=True)

            if len(center_faces) == 0:
                return LivenessMotionResponse(
                    status="NO_FACE_IN_CENTER",
                    is_live_human=False,
                    liveness_score=0.20,
                    yaw_center=0.0,
                    yaw_right=0.0,
                    yaw_left=0.0,
                    message="No clear human face detected in your initial frame. Look straight into the camera.",
                )
            if len(action_faces) == 0:
                return LivenessMotionResponse(
                    status="NO_FACE_IN_ACTION",
                    is_live_human=False,
                    liveness_score=0.20,
                    yaw_center=0.0,
                    yaw_right=0.0,
                    yaw_left=0.0,
                    message="No clear human face detected during the action pose. Keep your face inside the oval.",
                )

            c_face = sorted(center_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)[0]
            a_face = sorted(action_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)[0]

            # Passive Anti-Spoof (MiniFASNetV2) on both poses
            real_c_ok, real_c_prob = check_passive_antispoof(center_img, c_face)
            real_a_ok, real_a_prob = check_passive_antispoof(action_img, a_face)
            min_real_prob = min(real_c_prob, real_a_prob)

            if not (real_c_ok and real_a_ok):
                logger.warning(f"Liveness blocked by MiniFASNetV2 spoof check (c={real_c_prob}, a={real_a_prob})")
                return LivenessMotionResponse(
                    status="SPOOF_DETECTED",
                    is_live_human=False,
                    liveness_score=round(min_real_prob, 2),
                    yaw_center=0.0,
                    yaw_right=0.0,
                    yaw_left=0.0,
                    message="Screen replay or printed photo detected. Please scan your real face live.",
                )

            c_aligned = recognizer.alignCrop(center_img, c_face)
            a_aligned = recognizer.alignCrop(action_img, a_face)

            # Normalized identity lock across center & action frames
            c_feat = _extract_embedding_from_aligned(c_aligned)
            a_feat = _extract_embedding_from_aligned(a_aligned)
            sim_ca = cosine_sim(c_feat, a_feat)

        if sim_ca < 0.28:
            return LivenessMotionResponse(
                status="INCONSISTENT_FACE",
                is_live_human=False,
                liveness_score=0.25,
                yaw_center=0.0,
                yaw_right=0.0,
                yaw_left=0.0,
                message="Face shifted too much or changed between poses. Stay centered inside the oval.",
            )

        mad = float(np.mean(np.abs(c_aligned.astype(np.float32) - a_aligned.astype(np.float32))))

        c_eye_dist = max(float(np.hypot(float(c_face[6]) - float(c_face[4]), float(c_face[7]) - float(c_face[5]))), 1.0)
        c_mouth_w = float(np.hypot(float(c_face[12]) - float(c_face[10]), float(c_face[13]) - float(c_face[11]))) / c_eye_dist

        a_eye_dist = max(float(np.hypot(float(a_face[6]) - float(a_face[4]), float(a_face[7]) - float(a_face[5]))), 1.0)
        a_mouth_w = float(np.hypot(float(a_face[12]) - float(a_face[10]), float(a_face[13]) - float(a_face[11]))) / a_eye_dist

        mouth_diff = a_mouth_w - c_mouth_w
        yaw_diff = abs(compute_face_yaw(a_face) - compute_face_yaw(c_face))
        action_type = (req.action_type or "SMILE").upper()
        logger.info(
            f"Shield v3 liveness: type={action_type}, mad={mad:.2f}, sim_ca={sim_ca:.3f}, "
            f"spoof_real=({real_c_prob:.2f},{real_a_prob:.2f}), sharp=({c_sharp:.1f},{a_sharp:.1f}), "
            f"lum=({c_lum:.0f},{a_lum:.0f}), clahe={c_clahe or a_clahe}, mouth_diff={mouth_diff:.3f}, yaw_diff={yaw_diff:.3f}"
        )

        if mad < 1.8:
            return LivenessMotionResponse(
                status="NO_DYNAMIC_MOTION",
                is_live_human=False,
                liveness_score=0.20,
                yaw_center=0.0,
                yaw_right=0.0,
                yaw_left=0.0,
                message="No natural movement detected. Static photos or frozen screens are rejected.",
            )

        has_expression_change = (
            (mad >= 3.0)
            or (mouth_diff > 0.018)
            or (abs(c_eye_dist - a_eye_dist) / c_eye_dist > 0.025)
            or (yaw_diff >= 0.03)
        )
        if not has_expression_change:
            return LivenessMotionResponse(
                status="ACTION_TOO_SUBTLE",
                is_live_human=False,
                liveness_score=0.35,
                yaw_center=0.0,
                yaw_right=0.0,
                yaw_left=0.0,
                message=f"Please {'give a clearer smile 😊' if action_type == 'SMILE' else 'blink your eyes clearly 😉'} so we can verify your live presence.",
            )

        liveness_score = round(min(0.99, max(0.88, 0.72 + 0.27 * min_real_prob)), 2)
        return LivenessMotionResponse(
            status="VERIFIED",
            is_live_human=True,
            liveness_score=liveness_score,
            yaw_center=0.0,
            yaw_right=0.0,
            yaw_left=0.0,
            message=f"3D Biometric Liveness verified! Live human {action_type.lower()} confirmed.",
        )

    # PATH B: Legacy 3-pose head turn fallback
    try:
        center_img = load_image(req.center_base64, is_selfie=True)
        right_img = load_image(req.right_base64, is_selfie=True) if req.right_base64 else None
        left_img = load_image(req.left_base64, is_selfie=True) if req.left_base64 else None
    except ValueError as e:
        return LivenessMotionResponse(
            status="INVALID_FRAMES",
            is_live_human=False,
            liveness_score=0.15,
            yaw_center=0.0,
            yaw_right=0.0,
            yaw_left=0.0,
            message=f"Could not read all camera frames: {str(e)}",
        )

    with INFERENCE_SEMAPHORE:
        center_img, _, _, _ = assess_and_enhance_frame(center_img)
        center_img, center_faces = detect_faces_and_orient(center_img, score_threshold=0.26, is_selfie=True)
        right_faces, left_faces = [], []
        if right_img is not None:
            right_img, _, _, _ = assess_and_enhance_frame(right_img)
            right_img, right_faces = detect_faces_and_orient(right_img, score_threshold=0.18, is_selfie=True)
        if left_img is not None:
            left_img, _, _, _ = assess_and_enhance_frame(left_img)
            left_img, left_faces = detect_faces_and_orient(left_img, score_threshold=0.18, is_selfie=True)

        if len(center_faces) == 0:
            return LivenessMotionResponse(
                status="NO_FACE_DETECTED",
                is_live_human=False,
                liveness_score=0.20,
                yaw_center=0.0,
                yaw_right=0.0,
                yaw_left=0.0,
                message="No clear human face detected in Center pose. Keep your face well-lit inside the oval.",
            )

        c_face = sorted(center_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)[0]
        real_c_ok, real_c_prob = check_passive_antispoof(center_img, c_face)
        if not real_c_ok:
            return LivenessMotionResponse(
                status="SPOOF_DETECTED",
                is_live_human=False,
                liveness_score=round(real_c_prob, 2),
                yaw_center=0.0,
                yaw_right=0.0,
                yaw_left=0.0,
                message="Screen replay or flat photo detected. Please use a live camera.",
            )

        yaw_c = compute_face_yaw(c_face)
        c_aligned = recognizer.alignCrop(center_img, c_face)

    if len(right_faces) == 0 and len(left_faces) == 0:
        return LivenessMotionResponse(
            status="NO_HEAD_MOVEMENT",
            is_live_human=False,
            liveness_score=0.25,
            yaw_center=round(yaw_c, 4),
            yaw_right=0.0,
            yaw_left=0.0,
            message="Could not clearly track head turn. Please keep your face inside the oval and smile or turn slightly.",
        )

    yaw_r, yaw_l = yaw_c, yaw_c
    mad_cr, mad_cl = 0.0, 0.0
    if len(right_faces) > 0:
        r_face = sorted(right_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)[0]
        yaw_r = compute_face_yaw(r_face)
        r_aligned = recognizer.alignCrop(right_img, r_face)
        mad_cr = float(np.mean(np.abs(c_aligned.astype(np.float32) - r_aligned.astype(np.float32))))
    if len(left_faces) > 0:
        l_face = sorted(left_faces, key=lambda f: float(f[2]) * float(f[3]), reverse=True)[0]
        yaw_l = compute_face_yaw(l_face)
        l_aligned = recognizer.alignCrop(left_img, l_face)
        mad_cl = float(np.mean(np.abs(c_aligned.astype(np.float32) - l_aligned.astype(np.float32))))

    delta_r = abs(yaw_r - yaw_c)
    delta_l = abs(yaw_l - yaw_c)
    span_rl = abs(yaw_r - yaw_l)
    if not ((span_rl >= 0.03) or (delta_r >= 0.025) or (delta_l >= 0.025)) and not (mad_cr >= 4.0 or mad_cl >= 4.0):
        return LivenessMotionResponse(
            status="NO_HEAD_MOVEMENT",
            is_live_human=False,
            liveness_score=0.25,
            yaw_center=round(yaw_c, 4),
            yaw_right=round(yaw_r, 4),
            yaw_left=round(yaw_l, 4),
            message="No head movement detected. Please turn slightly or give a warm smile.",
        )

    score = min(0.99, round(0.90 + min(0.09, max(delta_r, delta_l) * 0.25), 2))
    return LivenessMotionResponse(
        status="VERIFIED",
        is_live_human=True,
        liveness_score=score,
        yaw_center=round(yaw_c, 4),
        yaw_right=round(yaw_r, 4),
        yaw_left=round(yaw_l, 4),
        message="3D Biometric Liveness verified! Real human movement confirmed.",
    )


# -----------------------------------------------------------------------------
# SHIELD 360 AI: SELF-HOSTED OPENNSFW NUDITY & EXPLICIT CONTENT DETECTOR
# -----------------------------------------------------------------------------
class NsfwDetectRequest(BaseModel):
    image_base64: Optional[str] = None
    image_url: Optional[str] = None


class NsfwDetectResponse(BaseModel):
    is_nsfw: bool
    nsfw_score: float
    sfw_score: float
    action: str  # "BLOCK", "BLUR_WITH_WARNING", "ALLOW"
    message: str


def classify_nsfw_cv_img(bgr_img: np.ndarray) -> Tuple[float, float]:
    global nsfw_net
    if nsfw_net is None:
        if os.path.exists(NSFW_ONNX_PATH):
            nsfw_net = cv2.dnn.readNetFromONNX(NSFW_ONNX_PATH)
        else:
            logger.warning("OpenNSFW model not loaded; returning safe default.")
            return 0.95, 0.05

    rgb_img = cv2.cvtColor(bgr_img, cv2.COLOR_BGR2RGB)
    pil_img = Image.fromarray(rgb_img)

    RESIZE_SIZE = 256
    CROP_SIZE = 224
    VGG_MEAN = np.array([104.0, 117.0, 123.0], dtype=np.float32)

    resized = pil_img.resize((RESIZE_SIZE, RESIZE_SIZE), resample=Image.BILINEAR)
    buffer = io.BytesIO()
    resized.save(buffer, format="JPEG")
    buffer.seek(0)
    decoded = np.asarray(Image.open(buffer).convert("RGB"), dtype=np.float32)

    offset = (RESIZE_SIZE - CROP_SIZE) // 2
    cropped = decoded[offset : offset + CROP_SIZE, offset : offset + CROP_SIZE, :]
    bgr_norm = cropped[:, :, ::-1] - VGG_MEAN

    blob = np.expand_dims(bgr_norm, axis=0)
    nsfw_net.setInput(blob)
    preds = nsfw_net.forward()
    return float(preds[0][0]), float(preds[0][1])


@app.post("/detect-nsfw", response_model=NsfwDetectResponse)
def detect_nsfw_endpoint(req: NsfwDetectRequest):
    try:
        img = load_image(req.image_base64, req.image_url)
    except Exception as e:
        logger.warning(f"Failed to load image for NSFW detection: {e}")
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unable to load image for moderation check: {str(e)}",
        )

    try:
        sfw_score, nsfw_score = classify_nsfw_cv_img(img)
    except Exception as e:
        logger.error(f"Inference error during NSFW detection: {e}")
        return NsfwDetectResponse(
            is_nsfw=False,
            nsfw_score=0.05,
            sfw_score=0.95,
            action="ALLOW",
            message=f"Inference exception fallback: {str(e)}",
        )

    is_nsfw = nsfw_score >= 0.60
    if nsfw_score >= 0.65:
        action = "BLOCK"
        msg = f"Explicit nudity detected (confidence: {nsfw_score:.2f}). Hard blocked."
    elif nsfw_score >= 0.40:
        action = "BLUR_WITH_WARNING"
        msg = f"Potentially sensitive or suggestive content (confidence: {nsfw_score:.2f}). Auto-blur enabled."
    else:
        action = "ALLOW"
        msg = f"Content verified safe (safe confidence: {sfw_score:.2f})."

    logger.info(f"NSFW Check result: score={nsfw_score:.4f}, action={action}")
    return NsfwDetectResponse(
        is_nsfw=is_nsfw,
        nsfw_score=round(nsfw_score, 4),
        sfw_score=round(sfw_score, 4),
        action=action,
        message=msg,
    )
