# SMS Call Bridge

Android app that forwards SMS and call history from your second phone to your own Telegram bot.

## Features

- **Live SMS forwarding** - every new SMS is sent to Telegram automatically
- **`/sms`** - exports all SMS as a readable TXT file
- **`/calls`** - exports call history as CSV with incoming/outgoing/missed type, duration, date, time and SIM/account
- **`/status`** - service and permission status
- **`/help`** - command list
- Foreground service with restart after reboot
- Bot token and chat ID are configured in the app (nothing hardcoded)
- Commands are accepted only from the configured chat ID

## Setup

1. Open Telegram, message **@BotFather**, send `/newbot`, and copy the bot token.
2. Send `/start` to your new bot from your main phone.
3. Install the APK on the second phone and open **SMS Call Bridge**.
4. Paste the bot token, tap **Auto-detect Chat ID**, then **Save**.
5. Tap **Grant Access** and allow SMS, call log and notification permissions.
6. Tap **Battery** and allow the app to run without battery optimization.
7. Tap **Start Service**.
8. Send `/help` to the bot from your main phone to verify.

## Commands

| Command | Result |
| --- | --- |
| `/sms` | All SMS as `sms_export_*.txt` |
| `/calls` | Call history as `call_history_*.csv` |
| `/status` | Service and permission status |
| `/help` | Command list |

## Notes

- SMS and call log permissions are restricted on Google Play. This app is meant for personal sideloading, not Play Store distribution.
- On Xiaomi/Redmi/POCO, also enable **Autostart** and set battery saver to **No restrictions** for this app.
- If live forwarding hits a network error, the SMS is queued and retried by the background service.

## Build

GitHub Actions builds a signed release APK on every push. The signing key is stored in the repository's Actions secrets, so future updates can be installed over the existing app without uninstalling it. The APK is available in the workflow run artifacts.
