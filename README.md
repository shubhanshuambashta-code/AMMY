# AMMY 0.3 for Android

AMMY is a voice-control app for Android 14 and later. OPPO lists the K14x 5G with ColorOS 15.

## Install and start

1. Copy **AMMY.apk** to your phone and open it. If you already installed an earlier AMMY build, choose **Update**. Android may ask you to allow installs from the app you used to open the APK.
2. Open AMMY and tap **Start listening**. Allow microphone access and notifications so you can see and stop the service.
3. In **Accessibility settings**, enable **AMMY phone controls**. It lets AMMY read visible labels, click controls, and enter text on your spoken commands. You can turn it off in Settings.
4. With the phone unlocked, say **“Hey AMMY, open Calculator.”** Say the wake phrase and command in one sentence, or pause briefly after the wake phrase.
5. Use the notification, the app, or **“Hey AMMY, stop listening”** to turn off the microphone.

If Android marks Accessibility access as restricted for the APK, review the permission above. On devices that offer it, open **Settings → Apps → AMMY**, use the top-right menu to **Allow restricted settings**, then return to Accessibility. ColorOS labels can vary.

## Voice commands

| Say after “Hey AMMY” | AMMY does |
| --- | --- |
| Google search for train times | Opens Google results in your browser |
| Open WhatsApp | Opens an installed app matching its launcher name |
| Go home, go back, recent apps | Navigates Android |
| Show notifications, quick settings, lock phone | Opens a system surface or locks the phone |
| Scroll down, scroll up | Scrolls the active screen |
| Tap Search | Clicks a visible control with that accessibility label |
| Read screen | Reads up to 12 visible labels aloud, skipping password fields |
| Type I’ll be there at six | Inserts the spoken text in the selected field |
| Start dictation | Types successive phrases in the same selected field until you say “stop dictation”, switch fields, or stop speaking for a minute |
| Reply with I’ll be there at six | Types a reply in the selected message box |
| Send reply | Clicks the visible Send control when the app exposes it |
| What time is it, battery level | Speaks the time or battery level, including when locked if the listener is still running |

For a reply, open the intended conversation and select its message box first. Dictate a draft, then say **“Hey AMMY, send reply”**. AMMY resolves the reply target from the conversation you have open. Apps need to expose editable text fields and accessible control labels for these commands to work.

## Search inside an app

Open the train app or other app you want to use. Say **“Hey AMMY, read screen”** to hear visible labels, or **“Hey AMMY, show search options”** to hear up to five visible search controls. **“Search it”** and **“search this”** also list those choices.

Say **“Hey AMMY, option two”** to select the second control. Then say **“Hey AMMY, search here for train 12951.”** If the app opens an extra form, first select the relevant search field by tapping it or saying its label. AMMY fills the selected search field and submits through the keyboard action when supported. Otherwise say **“Hey AMMY, tap Search”**, using the label that app shows. You can ask to read the screen again after the results load.

This workflow depends on the labels and actions exposed by the current app. AMMY does not infer which of several sections you mean from “this” alone or read text drawn as an image.

## Spoken replies

Say **“Hey AMMY, test your voice.”** AMMY uses the phone’s Android text-to-speech engine and tries English (India), then English (US). Raise media volume and check the phone's **Text-to-speech output** setting if it is silent. Select an English voice and install its voice data if Android offers that option. Spoken responses include screen labels, search choices, and prompts. Dictating a reply in a chat writes to its message box.

## While locked

Start the listener before locking. If AMMY hears an app-opening or Google search request while locked, it holds that request for one minute and opens it when you unlock. Screen reading, typing and sending need an unlocked screen. You can ask for the time or battery level while locked without opening an app.

AMMY keeps the CPU awake while listening, which uses battery. It uses repeated on-device English (US) speech sessions. There can be gaps between sessions, and ColorOS can suspend the listener. If Android needs the English (US) model, let it download, then tap **Start listening** again. Restart listening after reboot or if the notification disappears. Wake recognition while locked or screen-off has not been verified on the K14x.

## Build from source

Open this folder in Android Studio with JDK 17 and Android SDK 35. Sync the project and use **Build → Build App Bundle(s) / APK(s) → Build APK(s)**. AMMY has no third-party runtime dependencies.
