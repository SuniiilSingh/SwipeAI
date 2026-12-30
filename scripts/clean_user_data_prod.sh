#!/usr/bin/env bash
# ==============================================================================
# BlunderR Production Data Purge Script
# Cleans all user data (users, profiles, matches, chats, swipes, notifications)
# PRESERVES: Admin accounts, System settings, SafeDate venues, Micro-communities
# ==============================================================================

set -euo pipefail

BACKUP_DIR="/root/SwipeAI/backups"
TIMESTAMP=$(date +"%Y%m%d_%H%M%S")
BACKUP_FILE="${BACKUP_DIR}/swipeai_prod_backup_before_wipe_${TIMESTAMP}.sql.gz"

echo "=================================================================="
echo "⚡ Starting BlunderR Production User Data Cleanup"
echo "=================================================================="

# 1. Create safety backup
mkdir -p "${BACKUP_DIR}"
echo "📦 Step 1: Creating safety backup before wipe..."
docker exec swipeai-postgres pg_dump -U postgres swipeai_prod | gzip > "${BACKUP_FILE}"
echo "✅ Safety backup saved to: ${BACKUP_FILE} ($(du -h "${BACKUP_FILE}" | cut -f1))"

# 2. Atomic Truncate Transaction
echo "🗑️  Step 2: Purging all user tables and resetting IDs..."
docker exec -i swipeai-postgres psql -U postgres -d swipeai_prod << 'EOF'
BEGIN;

-- Purge all user activity, interactions, matches, and chats
TRUNCATE TABLE 
    chat_messages,
    matches,
    interactions,
    user_notifications,
    push_tokens,
    user_blocks,
    user_reports,
    user_contact_shields,
    upi_orders,
    payment_audit_logs,
    payment_execution_logs,
    support_tickets,
    account_deletion_logs,
    marketing_email_campaigns,
    user_astrology,
    desire_green_flags,
    desire_preferred_professions,
    user_desire_profiles,
    profile_languages,
    profiles,
    users
RESTART IDENTITY CASCADE;

COMMIT;
EOF

echo "✅ User tables truncated and IDs reset to 1."

# 3. Clean user upload attachments while keeping directories intact
echo "🧹 Step 3: Clearing uploaded media from volume..."
docker exec swipeai-backend find /app/uploads -mindepth 1 -maxdepth 2 -type f -delete 2>/dev/null || true
echo "✅ User upload media storage cleaned."

# 4. Restart backend container to flush in-memory entity caches
echo "🔄 Step 4: Restarting swipeai-backend to reset entity caches..."
docker restart swipeai-backend
sleep 5
docker exec swipeai-nginx nginx -s reload 2>/dev/null || true

# 5. Verify & Print Post-Cleanup Counts
echo "=================================================================="
echo "📊 Step 5: Verification of Clean Production Database:"
echo "=================================================================="
docker exec swipeai-postgres psql -U postgres -d swipeai_prod -c "
SELECT 
    (SELECT count(*) FROM users) AS remaining_users,
    (SELECT count(*) FROM profiles) AS remaining_profiles,
    (SELECT count(*) FROM matches) AS remaining_matches,
    (SELECT count(*) FROM chat_messages) AS remaining_messages,
    (SELECT count(*) FROM admin_accounts) AS preserved_admins,
    (SELECT count(*) FROM micro_communities) AS preserved_communities;
"

echo "✨ Production database is clean and ready for real users!"
