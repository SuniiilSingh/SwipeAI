#!/usr/bin/env python3
"""
Post Viral Campaign to Instagram using saved session or credentials.
"""

import os
import sys
import json
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
IMAGE_PATH = BASE_DIR / "website" / "images" / "blunder_campaign_creative_viral.jpg"
ENV_FILE = BASE_DIR / ".env.instagram"
SESSION_FILE = BASE_DIR / ".instagram_session.json"

CAPTION = """Be honest: when was the last time a match on a dating app actually turned into a real-life coffee date? ☕️

We noticed something broke in modern dating. People spend 8 months in a "talking stage", collect 200 matches like Pokémon cards, and never leave their couch.

So we built BlunderЯ with two strict rules:

1️⃣ The 72-Hour Self-Destruct Rule: You match, you talk, and you set a date within 72 hours. If you don't, the chat vanishes forever. No penpals allowed.
2️⃣ 100% 3D Face Verified: Every single member passes an anti-catfish 3D biometric scan before swiping. If you don't look like your photos today, you're out.

Would you survive a dating app that deletes your chats if you don't meet up? Drop your take below 👇

🚀 BlunderЯ is officially live on Google Play (and direct on web). Link in bio to download.

Tag that one friend who has been on a 6-month talking stage 💀
.
.
.
#BlunderR #DatingApps #ModernDating #MumbaiSingles #BangaloreSingles #DelhiNCR #TalkingStage #AntiGhosting #RelationshipGoals #DatingHumor #RealDatesOnly #CatfishFree"""

def load_env():
    if ENV_FILE.exists():
        with open(ENV_FILE, "r") as f:
            for line in f:
                line = line.strip()
                if line and not line.startswith("#") and "=" in line:
                    k, v = line.split("=", 1)
                    k = k.strip()
                    v = v.strip().strip('"').strip("'")
                    if k not in os.environ:
                        os.environ[k] = v

def main():
    load_env()
    from instagrapi import Client

    username = os.getenv("INSTAGRAM_USERNAME", "blunderr.in")
    password = os.getenv("INSTAGRAM_PASSWORD", "")
    session_id = os.getenv("INSTAGRAM_SESSION_ID", "")

    if not IMAGE_PATH.exists():
        print(f"❌ Image not found at {IMAGE_PATH}", file=sys.stderr)
        sys.exit(1)

    print(f"🚀 Preparing to publish viral campaign to Instagram account: @{username}")
    print(f"📸 Image path: {IMAGE_PATH}")

    cl = Client()
    # Bypass deprecated /v1/qe/expose/ endpoint
    cl.expose = lambda *args, **kwargs: True

    logged_in = False

    # Try cached session file first
    if SESSION_FILE.exists():
        try:
            print("🔄 Attempting login via saved session file...")
            cl.load_settings(SESSION_FILE)
            cl.login(username, password)
            logged_in = True
            print("✅ Saved session validated successfully!")
        except Exception as e:
            print(f"⚠️ Saved session file expired ({e}). Attempting fallback login...")

    # Try session_id from env
    if not logged_in and session_id:
        try:
            print("🔑 Attempting login via session ID cookie...")
            cl.login_by_sessionid(session_id)
            cl.dump_settings(SESSION_FILE)
            logged_in = True
            print("✅ Logged in successfully via session ID!")
        except Exception as e:
            print(f"⚠️ Failed session ID login ({e}). Trying credentials...")

    # Fallback to username & password
    if not logged_in:
        if not password:
            print("❌ No password provided and sessions failed.", file=sys.stderr)
            sys.exit(1)
        print("🔑 Logging in with username and password...")
        cl.login(username, password)
        cl.dump_settings(SESSION_FILE)
        print("✅ Logged in successfully with credentials!")

    print("\n⏳ Uploading photo and caption to Instagram feed...")
    media = cl.photo_upload(IMAGE_PATH, caption=CAPTION)
    print("\n🎉 SUCCESS! Viral Campaign Post is LIVE on Instagram!")
    print(f"📌 Post PK: {media.pk}")
    print(f"📌 Post Code: {media.code}")
    print(f"🔗 View Post: https://www.instagram.com/p/{media.code}/")

if __name__ == "__main__":
    main()
