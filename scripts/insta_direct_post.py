#!/usr/bin/env python3
"""
BlunderR Direct Instagram Publisher (Zero Facebook / No Meta API required)
Logs in directly to Instagram using instagrapi and publishes posts or stories.
"""

import os
import sys
import argparse
from pathlib import Path

# Preset creatives
BASE_DIR = Path(__file__).resolve().parent.parent
DOWNLOADS_DIR = BASE_DIR / "website" / "downloads"

PRESETS = {
    "carousel_2027": {
        "title": "5-Slide Carousel: Why BlunderR Is the Best Dating App for 2027",
        "is_carousel": True,
        "files": [
            BASE_DIR / "website" / "images" / "campaign_2027" / "carousel_1_hook.jpg",
            BASE_DIR / "website" / "images" / "campaign_2027" / "carousel_2_problem.jpg",
            BASE_DIR / "website" / "images" / "campaign_2027" / "carousel_3_trust.jpg",
            BASE_DIR / "website" / "images" / "campaign_2027" / "carousel_4_action.jpg",
            BASE_DIR / "website" / "images" / "campaign_2027" / "carousel_5_cta.jpg",
        ],
        "caption": """Save this before you waste another Friday night on dead matches 🔖👇

Why BlunderR is engineered to be the best dating app for 2027:

1️⃣ 100% 3D Biometric Liveness — Zero 2018 catfish photos. Every face is checked live against uploaded photos.
2️⃣ Work/Alumni Badges + Friend Vouches — Real accountability from people who know them.
3️⃣ The 72-Hour Real-Date Clock — Match, vibe on live Virtual Chai, and make plans in 72h or the chat clears.
4️⃣ SafeDate SOS — Live venue check-in & guardian safety timer built in.

Swipe through all 5 slides and tag a single friend who is ready for real dates in 2027 🔥

📲 Live now on Google Play — link in bio.

.
.
#BestDatingApp2027 #BlunderR #DatingInIndia #BangaloreDating #MumbaiSingles #DelhiNCR #AntiGhosting #CatfishFree #RealDatesOnly #ModernDating #RelationshipGoals #SaveThisPost"""
    },
    "scorecard_2027": {
        "title": "2027 Industry Dating Scorecard",
        "file": BASE_DIR / "website" / "images" / "campaign_2027" / "poster_scorecard_2027.jpg",
        "caption": """The 2027 Dating Report Card 📊🔥

Legacy swipe apps built a casino that rewards collecting 500 dead matches.
BlunderR built an accountability engine for real-world dates:

✓ 3D Liveness Scan (Zero Catfish)
✓ 72-Hr Match-to-Date Rule
✓ Friend Vouches + Work/Alumni Badges
✓ Virtual Chai Audio/Video Calls
✓ SafeDate SOS Check-in Timer

Which feature matters MOST to you in 2027? Drop your pick below 👇

📲 Download BlunderR on Google Play — link in bio.

.
.
#BlunderR #BestDatingApp2027 #DatingRewritten #NoMoreGhosting #VerifiedDating #BangaloreLife #MumbaiDating #SingleInIndia"""
    },
    "hottake_2027": {
        "title": "Unpopular Opinion 2027 Poll Poster",
        "file": BASE_DIR / "website" / "images" / "campaign_2027" / "poster_hottake_2027.jpg",
        "caption": """Hot take for 2027: Dating apps should auto-delete any match where neither person makes a real plan in 72 hours. ⏱️💀

Comment "1" if you AGREE or "2" if that is TOO STRICT 👇

Tag that friend who stays in a texting stage for 4 months 👀

📲 Built into BlunderR — now live on Google Play (link in bio).

.
.
#DatingHotTake #BlunderR #72HourRule #TalkingStage #ModernDating2027 #DatingInIndia #BangaloreSingles #MumbaiSingles #DelhiDating"""
    },
    "reel_2027": {
        "title": "Vertical Motion Reel: Best Dating App for 2027",
        "is_reel": True,
        "file": BASE_DIR / "website" / "images" / "campaign_2027" / "reel_2027_viral.mp4",
        "thumbnail": BASE_DIR / "website" / "images" / "campaign_2027" / "reel_2027_cover.jpg",
        "caption": """2026: 4 months of "hey wyd" and zero dates.
2027: 3D verified, friend-vouched, live Virtual Chai, and a real coffee date locked in 72 hours. ⚡☕

Welcome to BlunderR — built to be the best dating app for 2027.

📲 Download on Google Play (link in bio) & send this Reel to a friend who refuses to settle for penpals!

.
.
#BlunderR #BestDatingApp2027 #ReelsIndia #DatingReels #BangaloreDating #MumbaiSingles #NoCatfish #AntiGhosting #DatingAppIndia"""
    },
    "story_2027": {
        "title": "2027 Viral Campaign Story",
        "is_story": True,
        "file": BASE_DIR / "website" / "images" / "campaign_2027" / "story_2027_promo.jpg",
        "caption": ""
    },
    "brand_hero": {
        "title": "Brand Hero Ad",
        "file": DOWNLOADS_DIR / "blunderr_brand_hero_ad.jpg",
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
        "file": DOWNLOADS_DIR / "blunderr_brand_manifesto_ad.jpg",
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
        "file": DOWNLOADS_DIR / "blunderr_instagram_tara_ad.jpg",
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
        "file": DOWNLOADS_DIR / "blunderr_instagram_male_ad.jpg",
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
        "file": DOWNLOADS_DIR / "blunderr_instagram_story_ad.jpg",
        "is_story": True,
        "caption": ""
    },
    "viral_2026": {
        "title": "Stop Collecting Talking Stages (2026 Viral Drop)",
        "file": BASE_DIR / "website" / "images" / "blunderr_viral_2026_post.jpg",
        "caption": """Send this to someone who has been "planning to meet this weekend" for 4 months 💀👇

Modern dating apps turned into match-collecting museums. You collect 200 matches, send three dry "hey wyd" texts, and meet zero people.

We built BlunderR to cancel the 6-month talking stage:

⏱️ The 72-Hour Real Date Rule — Match, vibe, and lock in a real plan in 72 hours, or the chat vanishes forever.
🛡️ 100% 3D Biometric Liveness — Zero 2018 catfish pics. Look like your photos today or you don't get in.
💼 Work/Alumni Badges + 🤝 Friend Vouches — Real accountability from people who actually know them.
☕ Live Virtual Chai Calls + 🚨 SafeDate SOS — Screen the vibe safely before stepping out.

Honest poll: Would you survive an app that deletes your chats after 72 hours if you don't meet? 👇

📲 BlunderR is live on Google Play — link in bio.

.
.
#BlunderR #TalkingStage #StopSwiping #DatingInIndia #BangaloreDating #MumbaiSingles #DelhiNCR #AntiGhosting #CatfishFree #ModernDating #RealDatesOnly #Indiranagar #Bandra #DatingHumor"""
    },
    "feature_architecture": {
        "title": "Master 3D Product Feature Graphic",
        "file": DOWNLOADS_DIR / "blunderr_feature_architecture.jpg",
        "caption": """Dating apps in 2026 became everything they promised not to be:
Endless texting penpals, 2018 gym photos, ghosting graveyards, and zero actual dates.

So we re-engineered dating from the ground up: Meet BlunderR. 🔥

Here is our core product architecture:

🛡️ 100% 3D Biometric Liveness & DigiLocker ID (Zero Catfishes)
⚡ The 72-Hour Real Date Countdown (No Texting Penpals)
🔒 Strict 5-Match Limit (Zero Ghosting & Dead Chats)
🚨 SafeDate Shield™ (Emergency SOS & Live Venue Check-in)
✨ Vedic Astrology & Kundali Synergy (Cultural Compatibility)

Engineered for real humans who actually want to meet in the real world.

Bangalore & Mumbai: It’s time to upgrade your dating life.

📲 Tap the link in our bio to download the preview APK now!

.
.
#BlunderR #ProductDesign #DatingRewritten #StopSwiping #BangaloreDating #MumbaiSingles #RealDating #VerifiedHumans #DateSmart #Indiranagar #Bandra #TechInBangalore #StartupIndia"""
    }
}


def load_env():
    env_file = BASE_DIR / ".env.instagram"
    if env_file.exists():
        with open(env_file, "r") as f:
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

    parser = argparse.ArgumentParser(description="Directly post to Instagram without Facebook/Meta API")
    parser.add_argument("--username", default=os.getenv("INSTAGRAM_USERNAME"), help="Instagram username")
    parser.add_argument("--password", default=os.getenv("INSTAGRAM_PASSWORD"), help="Instagram password")
    parser.add_argument("--session-id", default=os.getenv("INSTAGRAM_SESSION_ID"), help="Instagram browser sessionid cookie")
    parser.add_argument("--post", default="brand_hero", choices=list(PRESETS.keys()), help="Creative preset to post")
    parser.add_argument("--session-file", default=str(BASE_DIR / ".instagram_session.json"), help="Session cache path")

    args = parser.parse_args()

    if not args.session_id and (not args.username or not args.password):
        print("❌ Error: Missing Instagram credentials.", file=sys.stderr)
        print("Provide either INSTAGRAM_SESSION_ID or INSTAGRAM_USERNAME and INSTAGRAM_PASSWORD.", file=sys.stderr)
        sys.exit(1)

    try:
        from instagrapi import Client
    except ImportError:
        print("❌ instagrapi not found. Run using .venv_social/bin/python.", file=sys.stderr)
        sys.exit(1)

    preset = PRESETS[args.post]

    if preset.get("is_carousel"):
        missing = [str(p) for p in preset["files"] if not Path(p).exists()]
        if missing:
            print(f"❌ Missing carousel images: {missing}", file=sys.stderr)
            sys.exit(1)
    else:
        photo_path = Path(preset["file"])
        if not photo_path.exists():
            print(f"❌ Media file not found: {photo_path}", file=sys.stderr)
            sys.exit(1)

    print(f"\n🔐 Connecting to Instagram as @{args.username}...")
    cl = Client()
    # Bypass deprecated /v1/qe/expose/ endpoint
    cl.expose = lambda *args, **kwargs: True

    # Reuse cached session if valid
    session_path = Path(args.session_file)
    logged_in = False
    if session_path.exists():
        try:
            print("🔄 Attempting login via saved session...")
            cl.load_settings(session_path)
            cl.login(args.username, args.password)
            logged_in = True
            print("✅ Session restored successfully!")
        except Exception as e:
            print(f"⚠️ Saved session expired or invalid ({e}), performing fresh login...")

    session_id = os.getenv("INSTAGRAM_SESSION_ID") or getattr(args, "session_id", None)

    if not logged_in and session_id:
        try:
            print("🔑 Logging into Instagram via browser sessionid...")
            cl.login_by_sessionid(session_id)
            cl.dump_settings(session_path)
            logged_in = True
            print("✅ Logged in successfully via sessionid!")
        except Exception as e:
            print(f"⚠️ Failed login via sessionid ({e})")

    if not logged_in:
        print("🔑 Logging into Instagram with credentials...")
        cl.login(args.username, args.password)
        cl.dump_settings(session_path)
        print("✅ Logged in successfully! Session cached for future posts.")

    print(f"\n📸 Preparing to post: {preset['title']}")

    if preset.get("is_story"):
        print(f"📁 Story Image: {preset['file']}")
        print("⏳ Uploading as Instagram Story...")
        media = cl.photo_upload_to_story(Path(preset["file"]))
        print(f"\n🎉 SUCCESS! Story is LIVE on Instagram!")
        print(f"📌 Story ID: {media.pk}")
    elif preset.get("is_carousel"):
        files = [Path(p) for p in preset["files"]]
        print(f"📁 Carousel Slides ({len(files)}):", [f.name for f in files])
        print("⏳ Uploading Carousel Album with caption & hashtags...")
        media = cl.album_upload(files, caption=preset["caption"])
        print(f"\n🎉 SUCCESS! Carousel Post is LIVE on Instagram!")
        print(f"📌 Post ID: {media.pk}")
        print(f"🔗 View Post: https://www.instagram.com/p/{media.code}/")
    elif preset.get("is_reel"):
        thumb = Path(preset["thumbnail"]) if preset.get("thumbnail") else None
        print(f"🎬 Reel Video: {preset['file']}")
        print("⏳ Uploading Instagram Reel...")
        media = cl.clip_upload(Path(preset["file"]), caption=preset["caption"], thumbnail=thumb)
        print(f"\n🎉 SUCCESS! Reel is LIVE on Instagram!")
        print(f"📌 Reel ID: {media.pk}")
        print(f"🔗 View Reel: https://www.instagram.com/reel/{media.code}/")
    else:
        print(f"📁 Image: {preset['file']}")
        print("⏳ Uploading as Feed Post with caption & hashtags...")
        media = cl.photo_upload(Path(preset["file"]), caption=preset["caption"])
        print(f"\n🎉 SUCCESS! Post is LIVE on Instagram!")
        print(f"📌 Post ID: {media.pk}")
        print(f"🔗 View Post: https://www.instagram.com/p/{media.code}/")


if __name__ == "__main__":
    main()
