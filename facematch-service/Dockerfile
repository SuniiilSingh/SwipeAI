FROM python:3.11-slim

WORKDIR /app

ENV PYTHONUNBUFFERED=1 \
    MODEL_DIR=/app/models

# Install dependencies and tools to download models
RUN apt-get update && apt-get install -y --no-install-recommends \
    wget \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Download official OpenCV Zoo ONNX model weights (YuNet, SFace, OpenNSFW) + InsightFace w600k_mbf + Silent-Face MiniFASNetV2
RUN mkdir -p /app/models && \
    wget -q -O /app/models/face_detection_yunet.onnx https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx && \
    wget -q -O /app/models/face_recognition_sface.onnx https://github.com/opencv/opencv_zoo/raw/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx && \
    wget -q -O /app/models/open_nsfw.onnx https://raw.githubusercontent.com/Robinbinu/yahoo-open-nsfw-onnx/main/src/yahoo_open_nsfw_onnx/open_nsfw.onnx && \
    wget -q -O /app/models/w600k_mbf.onnx https://huggingface.co/deepghs/insightface/resolve/main/buffalo_s/w600k_mbf.onnx && \
    wget -q -O /app/models/minifasnet_v2.onnx https://huggingface.co/danelcsb/face/resolve/main/minifasnet_v2.onnx && \
    ls -lh /app/models/

COPY main.py .

EXPOSE 5000

HEALTHCHECK --interval=15s --timeout=5s --start-period=5s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:5000/health')" || exit 1

CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "5000", "--workers", "1"]
