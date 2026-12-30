#!/usr/bin/env python3
"""
BlunderR Instagram Official Graph API Publisher
Publishes high-converting feed posts and stories directly to your Instagram Business / Creator account.
"""

import os
import sys
import time
import json
import argparse
import urllib.request
import urllib.parse
import urllib.error

GRAPH_API_VERSION = "v21.0"
GRAPH_API_BASE = f"https://graph.facebook.com/{GRAPH_API_VERSION}"

# Pre-defined creative packages
CREATIVES = {
    "brand_hero": {
        "title": "Brand Hero Ad",
        "image_url": "https://blunderr.in/downloads/blunderr_brand_hero_ad.jpg",
        "caption": """Dating apps in 2026 became everything they promised not to be:
Endless swiping, 2018 gym photos, ghosting graveyards, and zero actual dates.

So we built BlunderR. 🔥

Not another swipe casino. A dating network engineered for real humans who actually want to meet in the real world:

🛡️ 100% 3D Biometric Verified (Catfishes are physically impossible)
⚡ 72-Hour Real Date Rule (Matches expire unless you make plans)
🔒 5-Match Active Limit (Deep connections, zero texting penpals)

Bangalore & Mumbai: It’s time to upgrade your dating life.

📲 Download the preview APK now — Link in bio!

.
.
#BlunderR #DatingRewritten #StopSwiping #DatingAppIndia #BangaloreDating #MumbaiSingles #RealDating #VerifiedHumans #DateSmart #Indiranagar #Bandra #TechInBangalore"""
    },
    "brand_manifesto": {
        "title": "Brand Manifesto Ad",
        "image_url": "https://blunderr.in/downloads/blunderr_brand_manifesto_ad.jpg",
        "caption": """The 3 BlunderR Rules we live by: 🔥

1️⃣ Look like your photos. Period. (3D liveness scan makes catfishing impossible)
2️⃣ No texting penpals. (You have 72 hours to turn a match into a date)
3️⃣ Quality > Quantity. (Focus on 5 meaningful matches, not 500 dead chats)

Welcome to high-intent dating. Welcome to BlunderR.

Tap link in bio to download! 📲✨

#BlunderR #TheBlunderRCode #DatingRules #ModernDating #BangaloreLife #MumbaiDating #SingleInIndia #RealDates #DatingRewritten"""
    },
    "tara": {
        "title": "Tara Feed Ad",
        "image_url": "https://blunderr.in/downloads/blunderr_instagram_tara_ad.jpg",
        "caption": """"You look even better in person." ✨

That’s the only compliment you should ever hear on a first date.

Welcome to BlunderR — where every single match is 100% human, 100% verified, and actually looks like their photos.

What makes BlunderR different?
🛡️ 3D Biometric Liveness Check (Zero catfishes, zero fake profiles)
⚡ 72-Hour Real Date Countdown (No 6-month texting penpals)
🔒 Max 5 Active Matches (Real conversations, zero ghosting)

Stop swiping on dead profiles. Start meeting real people.

📲 Tap the link in our bio to download the preview build now!

.
.
#BlunderR #BangaloreDating #MumbaiSingles #Indiranagar #Koramangala #Bandra #DatingRewritten #NoCatfish #RealDates #SingleInIndia #DatingAppIndia #BangaloreLife #MumbaiLife #DateSmart"""
    },
    "kabir": {
        "title": "Kabir Feed Ad",
        "image_url": "https://blunderr.in/downloads/blunderr_instagram_male_ad.jpg",
        "caption": """Tired of guys who haven't updated their profile photos since 2018? 🤦‍♀️

Meet BlunderR: India’s first dating network built around 100% verified accountability and female safety.

On BlunderR:
✅ Every profile is verified with DigiLocker ID + 3D Liveness
✅ No bots, no married men hiding behind fake names
✅ The 72-Hour Rule: Either they ask you out respectfully, or the match expires
✅ Strict 5-match limit: No guys collecting 500 matches to play games

Dating with zero games and complete peace of mind.

📲 Tap the link in our bio to join BlunderR today!

.
.
#BlunderR #WomenInBangalore #MumbaiGirls #SafeDating #BangaloreDating #MumbaiSingles #NoMoreCatfish #ModernDating #Indiranagar #BandraWest #DatingAppIndia #HighIntentDating #RealConnections"""
    },
    "story": {
        "title": "Bangalore Launch Story",
        "image_url": "https://blunderr.in/downloads/blunderr_instagram_story_ad.jpg",
        "media_type": "STORIES",
        "caption": ""
    }
}


def load_env_credentials():
    """Load credentials from .env.instagram if present"""
    env_file = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), ".env.instagram")
    if os.path.exists(env_file):
        with open(env_file, "r") as f:
            for line in f:
                line = line.strip()
                if line and not line.startswith("#") and "=" in line:
                    k, v = line.split("=", 1)
                    k = k.strip()
                    v = v.strip().strip('"').strip("'")
                    if k not in os.environ:
                        os.environ[k] = v


def make_request(url, data=None):
    headers = {"User-Agent": "BlunderR-Instagram-Publisher/1.0"}
    encoded_data = None
    if data is not None:
        encoded_data = urllib.parse.urlencode(data).encode("utf-8")
        headers["Content-Type"] = "application/x-www-form-urlencoded"

    req = urllib.request.Request(url, data=encoded_data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        err_msg = e.read().decode("utf-8")
        print(f"❌ Meta Graph API Error ({e.code}): {err_msg}", file=sys.stderr)
        try:
            err_json = json.loads(err_msg)
            return {"error": err_json.get("error", {})}
        except Exception:
            return {"error": {"message": err_msg}}
    except Exception as e:
        print(f"❌ Network request error: {e}", file=sys.stderr)
        return {"error": {"message": str(e)}}


def publish_post(account_id, access_token, creative_key):
    if creative_key not in CREATIVES:
        print(f"❌ Unknown creative key: {creative_key}. Choose from: {list(CREATIVES.keys())}")
        return False

    creative = CREATIVES[creative_key]
    print(f"\n🚀 Initiating Instagram post: {creative['title']}...")
    print(f"📸 Image URL: {creative['image_url']}")

    # Step 1: Create Media Container
    container_payload = {
        "image_url": creative["image_url"],
        "access_token": access_token
    }
    if creative.get("media_type") == "STORIES":
        container_payload["media_type"] = "STORIES"
    else:
        container_payload["caption"] = creative["caption"]

    print("⏳ Step 1/3: Creating Meta Media Container...")
    create_url = f"{GRAPH_API_BASE}/{account_id}/media"
    res = make_request(create_url, container_payload)

    if "error" in res:
        print("❌ Failed to create media container.")
        return False

    creation_id = res.get("id")
    print(f"✅ Container created! ID: {creation_id}")

    # Step 2: Check Container Status
    print("⏳ Step 2/3: Verifying media processing status...")
    status_url = f"{GRAPH_API_BASE}/{creation_id}?fields=status_code&access_token={access_token}"
    for attempt in range(12):
        time.sleep(3)
        status_res = make_request(status_url)
        status_code = status_res.get("status_code", "UNKNOWN")
        print(f"   Status: {status_code} (attempt {attempt + 1}/12)")
        if status_code in ["FINISHED", "READY"]:
            break
        elif status_code == "ERROR":
            print("❌ Meta processing error on media container.")
            return False

    # Step 3: Publish Container
    print("⏳ Step 3/3: Publishing to your Instagram profile...")
    publish_url = f"{GRAPH_API_BASE}/{account_id}/media_publish"
    publish_res = make_request(publish_url, {
        "creation_id": creation_id,
        "access_token": access_token
    })

    if "error" in publish_res:
        print("❌ Failed to publish post.")
        return False

    media_id = publish_res.get("id")
    print(f"\n🎉 SUCCESS! Post is LIVE on Instagram!")
    print(f"📌 Instagram Post ID: {media_id}")
    return True


def main():
    load_env_credentials()
    parser = argparse.ArgumentParser(description="Publish BlunderR marketing posts to Instagram")
    parser.add_argument("--account-id", default=os.getenv("INSTAGRAM_ACCOUNT_ID"), help="Instagram Business Account ID")
    parser.add_argument("--token", default=os.getenv("INSTAGRAM_ACCESS_TOKEN"), help="Meta Graph User Access Token")
    parser.add_argument("--post", default="brand_hero", choices=list(CREATIVES.keys()), help="Creative to post")

    args = parser.parse_args()

    if not args.account_id or not args.token:
        print("❌ Missing Instagram credentials.")
        print("Please provide --account-id and --token, or set INSTAGRAM_ACCOUNT_ID and INSTAGRAM_ACCESS_TOKEN.")
        sys.exit(1)

    success = publish_post(args.account_id, args.token, args.post)
    if not success:
        sys.exit(1)


if __name__ == "__main__":
    main()
