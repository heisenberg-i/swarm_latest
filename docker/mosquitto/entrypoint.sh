#!/bin/sh
# PURPOSE: Ensure Mosquitto has a password file before start (no anonymous access).
set -e
PASSWD=/mosquitto/data/passwd
CONF=/mosquitto/config/mosquitto.conf

if [ ! -f "$PASSWD" ] || [ ! -s "$PASSWD" ]; then
  USER="${MQTT_BACKEND_USER:-swarm-backend}"
  PASS="${MQTT_BACKEND_PASSWORD:-changeme-mqtt-backend}"
  echo "Creating Mosquitto password file for user '$USER' (override MQTT_BACKEND_USER/PASSWORD)."
  mosquitto_passwd -b -c "$PASSWD" "$USER" "$PASS"
fi
# Mosquitto drops to user mosquitto; a root-only 0700 passwd file makes the broker exit.
if id mosquitto >/dev/null 2>&1; then
  chown mosquitto:mosquitto "$PASSWD" 2>/dev/null || chown mosquitto "$PASSWD" || true
fi
chmod 0640 "$PASSWD"

exec /usr/sbin/mosquitto -c "$CONF"
