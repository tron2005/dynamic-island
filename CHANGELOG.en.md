# What's new

<!-- English version of CHANGELOG.md, shown in the app when it runs in English. A bullet may end with „→ Features“ (a tab name): the What's new window then shows a link that opens that tab. -->

## 1.46.1 — 2 Jan 2027
- The day overview now shows all-day events too: birthdays, holidays and time off. They are at the top under the time, today's and the ones that start tomorrow. → Features
- Fixed: with Calls or Alarm turned off and No double notifications turned on, a call or an alarm didn't pop up anywhere on an unlocked phone, it just rang. Now the island shows it in that case, and the settings say so under the switch when it's off.
- Fixed: the island now shows a ringing alarm even in an app where it otherwise hides, if the system wouldn't show it.
- Fixed: after the island restarted, it could show progress that has the lowest importance in Android and should stay hidden.

## 1.46.0 — 2 Jan 2027
- When the island loses a permission it used to have, it now says so itself. The most important one is notification access, without it the island shows no music, calls or messages. The Allow button opens the right place in the phone's settings.
- It does the same for the calendar, Bluetooth and the microphone, but only when a feature that needs them is on. Once you allow it, the feature turns itself back on. If you don't want this, tap Don't remind me.
- Fixed: with No double notifications turned on, if Puntik lost notification access, messages didn't pop up anywhere at all. Now the system shows them again for that time.

## 1.45.0 — 2 Jan 2027
- When Shizuku isn't running, for example after a phone restart, the island now says so itself, along with what doesn't work because of it. Tap to open Shizuku and start it. This is only for people who use Shizuku, and it reminds you once each time it stops. → Features
- You can turn the reminder off right in the message with Don't remind me, or on the Features tab under Advanced. You can try the message there too.
- Setup guide: if you have Shizuku, a new step lets you decide whether the island should use it, and sets it up right away. Everyone else finds a What is Shizuku link at the end.
- Advanced now explains what Shizuku is, and the features are split into those that only need allowing once and those that need Shizuku to be running.
- Fixed: turning off Use Shizuku under Advanced now also stops the HiLight rear light. It used to keep using Shizuku.
- Fixed: after updating Puntik, an old notification could pop up in the island again when the same app got a new one.

## 1.44.0 — 2 Jan 2027
- Notifications in landscape: with No double notifications turned on, messages didn't pop up at all when the phone was sideways, because the island is hidden there. Now the system shows them for that time, for example while navigating in the car. Turn the phone upright and they're back in the island.
- Fixed: Hide in full screen didn't recognize a video or a game, so the island and messages showed over them. Now the island hides within a second.
- Full-screen videos and games stay quiet, notifications wait in the shade. Full-screen navigation doesn't count as a video, so messages keep coming there, upright too.
- An incoming call and a ringing alarm show up even over a video or a game, upright or sideways, so you can answer or stop them right away.

## 1.43.1 — 1 Jan 2027
- A notification in the island shows when it arrived: instead of a constant “now” it changes to “5 min ago” after a while, and to a time such as 14:32 after an hour. Handy mostly for a notification you pin by holding it.
- When several are waiting, the time also appears next to the position, for example “1 of 2 · 5 min ago”.

## 1.43.0 — 1 Jan 2027
- Notifications by kind: for each app you choose what may appear in the island, for example messages yes but ads no. Go to Features → Apps, tap an app and open Kinds of notifications. → Features
- Kinds appear in the list by themselves as the app sends them, and each one shows when it last arrived. The island only remembers the name of the kind and the day, never the text.
- A kind you turn off won't show on the charging screen or in the summary after unlocking either. It stays in the notification shade. If you don't want it there, Android settings opens the place where you can turn it off completely.

## 1.42.0 — 1 Jan 2027
- New Day overview: hold your finger on the empty island and your day opens as a line with dots. Each dot is an event (a longer event is a longer dot), a ring is your alarm, and midnight carries the name of the next day. → Features
- Below the line are the three nearest things and how soon they start; at the top the time, the battery and an estimate of how long it lasts. At the bottom you see how many notifications are waiting and from which apps. Everything can be tapped.
- Turn it on in Features → Day overview, where you choose what it shows and try it right away. You can also put it on a different gesture. It never opens on a locked phone.

## 1.41.0 — 1 Jan 2027
- New option “Swipe sideways to delete from the shade too”: a notification you throw sideways in the island also disappears from the notification shade. It is off; turn it on in Features. → Features
- In case of a slip, the island offers Undo for 4 seconds. The notification is only deleted from the shade after that, so nothing gets lost. If you threw away several in a row, one tap brings them all back.
- If another message arrives in the chat in the meantime, the notification stays in the shade. A swipe up still only closes it, and notifications that can't be deleted (such as a music player) stay too.

## 1.40.4 — 1 Jan 2027
- Close a notification in the island by swiping it up or sideways. A sideways swipe used to only flip through them, so it did nothing when there was just one. They all stay in the notification shade.
- When several are waiting, a sideways swipe throws away only the one shown and brings up the next, a swipe up closes them all at once.
- The notification now follows your finger and diagonal thumb swipes count too. Changed your mind? Let go where you started and it returns.
- A sideways swipe also closes short messages such as charging or connected headphones.
- Fixed: after closing a pinned notification, the next one stayed until you closed it too. Now it goes away by itself.

## 1.40.3 — 24 Dec 2026
- The app is now called Puntik (formerly Dynamic Island). Your settings, permissions and updates stay as they are, there is nothing to do. Look for the new name in the app list, in accessibility and among the screen savers.
- About: added the licences of the third-party code and icons the app uses (Shizuku API and Material Icons). Tap one to read it. → About
- About shows only the last three versions, tap to see the older ones. That makes Report a problem quicker to reach. → About
- Rear light: the description now says that only the Pixel 11 Pro, Pro XL and Pro Fold have it. On other phones the main switch no longer mentions it either.

## 1.40.2 — 24 Dec 2026
- Tidier settings: even spacing below buttons, the tests in Overview in a regular grid, the Try it button always on the left, and the small player options in two rows so longer names fit. → Overview
- A finished timer stays at 00:00 instead of counting below zero. A ringing timer still shows how long it has been ringing.
- Fixed: after many restarts, Island status miscounted how long it took the island to come back. → Overview
- Fixed: after changing the theme or language, sliders (position and size, timing) showed the wrong value even though the saved one was right. → Look
- Light mode: green text is darker and easier to read.

## 1.40.1 — 24 Dec 2026
- Locked phone: for navigation, calendar events and other activities the island only shows the icon, time and progress. The name, place and text appear after unlocking, and tapping the island offers it. A ringing alarm still has its buttons right away. → Features
- Fixed: a notification opened from the charging screen leaves the shade only once it really opens after unlocking. Before, it disappeared even if you cancelled the unlock.
- The main switch now also turns off the charging screen and the rear light. → Overview
- Report a problem: the public report on GitHub no longer includes the names of your apps or when they were open. → About
- A half-written reply survives rotating the phone.
- Verification codes: the island also finds codes with letters (such as A1B2C3) and no longer mistakes a year or a parcel number for a code.
- No double notifications (Shizuku): the island only brings back the system pop-ups it turned off itself. If you turned them off, they stay off. Advanced now says what to do before uninstalling. → Features
- Backup: a damaged file no longer crashes the app, and restoring also checks the microphone permission. Pinned text and photos are not saved to the phone's Google backup. → About
- After a major Android update the rear light turns itself off until we have tested it there.
- Small things: the wave on the charging screen no longer strains the phone, Restore the original look also turns off the glow around the album art, news from a work profile is not shown in full on the locked charging screen, and a failed pin no longer deletes the previous photo.

## 1.40.0 — 24 Dec 2026
- The island as the Android screen saver: in Settings → Display → Screen saver you can now pick Dynamic Island. Android starts it by itself while charging, it shows the clock in your style and the full charging screen with player and notifications opens right away. Its Settings button goes straight to the charging screen card. → Features
- The charging screen no longer hides under another screen saver. When the screen goes dark on the charger and Android starts its own screen saver (on a Pixel, for example the low-light clock), ours ends it and shows up – before, you only saw the system clock.
- The Charging screen card tells you whether the screen saver is set to Dynamic Island, and if not, how to set it. → Features

## 1.39.0 — 24 Dec 2026
- Notifications on the charging screen: a new one shows at the top for a few seconds, and the clock then keeps a small pill with app icons and a count at the bottom. Tap it for the list, tap a notification to open the app after unlocking. → Features
- Privacy on a locked phone: for messages, texts and emails the charging screen only says “New message” with the app name and count, news shows in full, and everything else follows what Android allows on the lock screen. Verification codes never show. If you unlock with your face and the charging screen stays, the full text appears.
- For each app in Apps in the island, choose what the charging screen shows: by privacy, full text even when locked, only that something came, or nothing. Notifications on the charging screen can also be turned off. → Features

## 1.38.1 — 23 Dec 2026
- New full-screen analog clock (replacing the oval): the dial follows the shape of the screen, ticks point to the centre, large 12, 3, 6 and 9, a red second hand and the day next to the centre (“WED 23”). Works upright and sideways and stays clear of the camera. On the charging screen it's called Hands – rectangle. → Features
- Fixed: when battery protection holds the charge at, say, 80 %, the island and the charging screen no longer say “Full at” with the current time.

## 1.38.0 — 23 Dec 2026
- Charging screen: lock the phone on the charger, or let it turn off by itself, and a big clock appears with the date, battery and time until full, and the next alarm. It also starts when the phone lies flat on a table (it turns sideways) and takes over from the system screen saver. Music controls work without unlocking, and at night everything turns dark red and dim. Leave by swiping up, unlocking or unplugging. Off after install. → Features
- Seven clock styles: simple, digital rain, sci-fi panel, digital, flip, and hands on a round or oval face. Pick one from live previews in settings, or swipe sideways on the charging screen. → Features
- Big player: when music plays, the charging screen shows a full-screen player in the same style as the island (Default, Retro, Cassette, Vinyl), including the art shape, background and colour. Swipe sideways for the clock, tap the song label at the bottom to go back.


## 1.37.0 — 23 Dec 2026
- HiLight rear light (Pixel 11 Pro, Pro XL and Pro Fold): the eight LEDs on the back show what the island shows. Notifications flash in the app's colour, incoming calls pulse green, alarms and timers orange, and plugging in the charger shows how full the battery is. Pick the effect (pulse, comet, rainbow) and brightness, and it stays dark at night. Needs Shizuku running and is off after install. → Features

## 1.36.0 — 23 Dec 2026
- Tidier settings: Features and Look are split into smaller groups, like Live activities, Shape and motion or Font. A collapsed group shows what's inside; tap it to expand. → Look
- Search settings: at the top of Overview, Features and Look, type for example “night” or “font” and the app takes you straight to the option and briefly highlights it.
- Lighter on the battery: animations that keep running in the island (bars, spinning vinyl, cassette) are drawn together, 25 times a second. With the Vinyl skin this saves about half the processing while music plays, and it looks the same.
- Shizuku after a restart: when Shizuku isn't running and hiding with the shade down is on, the Advanced card offers an Open Shizuku button and explains how to have it start after the phone restarts. → Features

## 1.35.0 — 23 Dec 2026
- Workouts in the island: when Strava, Mapy.com, Garmin or another sports app records a workout, the island shows the running time on the left and the distance on the right. Expanded, it also shows pace or speed in large type. Try it with the Workout button on the Overview tab. → Overview
- Song lyrics: the expanded player shows what's being sung, line by line. The option is in Look under the player and is off after installing: lyrics are downloaded from LRCLIB when you expand the player, and only the song title, artist and length are sent. → Look
- Visualizer that follows the real music: the bars in the island can move with what's actually playing. Android asks for microphone permission for this even though nothing is recorded; without it the bars move like before. → Look
- Hide when the shade is down: when you pull down the notification shade or quick settings, the island disappears while you're still pulling and comes back when you close it. It's in Advanced (Shizuku) and works only while Shizuku is running. → Features

## 1.34.0 — 22 Dec 2026
- Two activities on both sides of the camera: instead of a bubble, the album art or a call can sit left of the camera and a timer, navigation or download with its time on the right. Tap a side to expand that one. → Features
- What comes first: when music plays and a timer runs, choose whether the island mainly shows the live activity or the music. Both options are in Features under Two activities at once, and every change shows right away. → Features

## 1.33.0 — 22 Dec 2026
- Touch response: the small island gives a gentle squeeze under your finger and springs back, so you can tell it noticed the touch. Turn it off in Look under Behaviour. → Look
- Your own night: with Different at night, choose when night starts (8 to 11 pm) and when it ends (5 to 8 am). → Look

## 1.32.0 — 22 Dec 2026
- Outline and shadow: in Look under Behaviour give the island a fine outline that sets it apart from dark screens, a shadow for light ones, or both. The empty pill around the camera stays without them. → Look
- Expanded island colour: Black, Grey or From wallpaper. The small island around the camera stays black. → Look
- Different at night: from 10 pm to 7 am the expanded island can have its own colour and background, for example solid black so it does not glare in the dark. The preview shows the night look at any time. → Look
- Expand style: Smooth without a bounce, Default with a small bounce, or Bouncy for a springier expand. Every change shows right away on a sample notification. → Look

## 1.31.0 — 22 Dec 2026
- App colour: in Features under Apps give any app its own colour. Its timer, progress and icon in live activities and the edge for its notifications then glow in that colour. The Try button shows a sample timer. → Features
- Expand live activity right away: for chosen apps a new timer, navigation or delivery shows expanded first and shrinks after a while. It doesn't expand inside the app itself. → Features

## 1.30.0 — 22 Dec 2026
- Choose the app icon: Default, Dark, Colourful or Simple, in Look under Colours, icon and language. After a change, settings close for a moment and open again. If the icon is on your home screen, your phone may remove it, so just add it again from the app list. → Look
- Island font: Default, Narrow, Serif or Mono, in Behaviour below the text size. Every change shows right away on a sample notification. → Look

## 1.29.0 — 22 Dec 2026
- Player in your own colour: next to the album art colour, the wallpaper colour and white there's now Custom with six colour dots. It colours the timeline, the visualizer and the art glow, and with the Art colour background the player background too. → Look
- New album art shapes: Cookie (a circle with gentle waves) and Flower (eight round petals). They apply to both the expanded and the small player. → Look

## 1.28.0 — 22 Dec 2026
- Hide status bar icons: with Advanced (Shizuku) choose which system icons disappear so they don't clash with the island, such as Do Not Disturb, vibrate, alarm, Bluetooth or Wi-Fi. You see the change right away. When you turn the island off, the icons come back, and anything you hid yourself elsewhere stays as it was. → Features

## 1.27.0 — 22 Dec 2026
- More vibration options: below Haptic feedback choose whether the island vibrates on controls, when charging and on events (ringer, Do Not Disturb, low battery…). The strength and these options only show when feedback is on. → Look
- Edge colour: for Thor, Neon and Fire choose the original colour, a colour from your wallpaper or one of seven custom ones. Every change plays the edge right away. → Look
- Fix: Keep screen on keeps running after an app update again. Android briefly disconnects the island during an update, which turned Keep screen on off.
- Fix: with haptic feedback off, the island no longer vibrates on hold and double tap.
- Fix: the What's new window now shows after an update even when you open the settings from recent apps. If the phone rebuilds the screen meanwhile (for example after a language change), it shows again until you close it.

## 1.26.0 — 22 Dec 2026
- The app speaks English: settings, the island, the setup guide and What's new. Phones set to Czech keep Czech, every other language gets English. → Look
- Language: in Look, in the Colours card, you can switch between Follow phone, Čeština and English without changing the language of the whole phone. → Look

## 1.25.0 — 22 Dec 2026
- Two activities at once: when two things run at the same time, for example music and a timer, the island shows one and the other appears as a small black bubble next to it. Music shows its album art, a timer or download its icon with a progress ring. → Overview
- Tap the bubble to expand it, hold it to open its app. Try it on Overview with the Two activities button, turn it off in Features. → Features

## 1.24.0 — 22 Dec 2026
- Island status: Overview shows since when the island has been running and whether the system stopped it in the last 7 days. If it did, you'll see when, why (for example low memory) and how soon it came back by itself. → Overview
- The History button shows starts, stops, returns, phone restarts and updates for 7 days. If the phone restricts the island, there's also an Allow background running button. → Overview
- Running in the background now shows on Overview on any phone as soon as the system stops the island. On Samsung and other strict phones it's always there as before. → Overview

## 1.23.0 — 22 Dec 2026
- Colours from wallpaper: in Look, in the new Colours card, switch the island from Vivid to From wallpaper. Charging, timer, downloads, Bluetooth and other events then glow in your wallpaper colours. Warnings stay red, calls green and the camera and microphone dots keep the system colours. A charging preview shows right after switching. → Look
- Settings appearance: light, dark or follow phone. The settings colours still come from your wallpaper, the island is always dark. → Look

## 1.22.1 — 21 Dec 2026
- Galaxy S26: the island fits the camera right after installing. The system reports the camera a little lower than it really is, the app now corrects it by itself. If you had already moved the island by hand, the shift is reset once so the corrections don't add up. The S26 is on the list of tested phones.
- Buttons in settings: when a long word doesn't fit, the text gets a little smaller instead of breaking the word onto two lines. Buttons in the Try it row no longer slide down.

## 1.22.0 — 21 Dec 2026
- Photos in notifications: when someone sends you a photo, the island shows a preview. In Features you can also set the number of notification text lines (2, 3 or 5).
- Reply from the island: messages have a Reply button. It opens a small box, you write a reply and send it without opening the app.
- Two new edges: Fire and Aurora. The edge can now also run when an alarm rings and on an incoming call.
- What's playing around you: when the Pixel recognises a song nearby by itself, the island shows it for a moment (turned on in Features).
- Island look: corners, animation speed, background transparency and text size. The player also gets a glow in the colour of the album art. Every change shows right away in a preview.

## 1.21.1 — 21 Dec 2026
- Fix: Keep screen on keeps the screen on even when the island is hidden at the moment, for example in the island settings or in an app where you hid it. Before, the phone went to sleep after a few seconds.

## 1.21.0 — 21 Dec 2026
- Summary after unlocking: after unlocking, the island shows for a few seconds how many notifications arrived meanwhile and from whom, the next meeting and the battery. Tap to open the notification shade. Turn it on in Features, try it on Overview with the Unlock button. → Features
- Unlock animation: a padlock briefly opens in the island and turns green. Turn it on in Features. → Features
- Player: on the right of the small island choose bars, a wave, dots, a scrolling song title or nothing. The timeline can be wavy or straight and its colour from the album art, from the wallpaper or white. → Look
- Vibration strength: light, medium or strong. → Look
- On the lock screen, tapping music, a timer or another activity first asks you to unlock (for example with your fingerprint) and then opens the app. Before, it opened hidden behind the lock screen. Pause, next song and answering a call still work without unlocking.
- Keep screen on survives an app update and keeps running with the remaining time.

## 1.20.0 — 21 Dec 2026
- Settings backup: Save to file stores the look, features, gestures, app choices and calibration. You choose where, for example Google Drive. After reinstalling or on a new phone, load the settings with Load from file. → About
- Before loading, the app asks and shows which day and phone the backup is from. A backup from another phone doesn't overwrite its island calibration. Calendar and Bluetooth without permission stay off and the app tells you which features to turn on again. → About

## 1.19.0 — 21 Dec 2026
- Pin to the island: in any app tap Share and choose Pin to the island. The text, link or photo stays in the small island as a red pin until you unpin it, even after a phone restart. Handy for a parking spot number, an address or a shopping list. → Features
- Tap the pin to expand it with Copy, Open (for links) and Unpin. Tap or hold again to see the whole content including the photo. When music is playing, the pin makes way for it, and it isn't shown on the lock screen. Try it in Features. → Features

## 1.18.1 — 21 Dec 2026
- Fix: timers and stopwatches from the Clock app show in the island again on Android 17. Clock now sends them in a new form that the island took for an empty notification. A running timer counts down in orange, a paused one shows the remaining time in white with Resume and Reset buttons. → Overview

## 1.18.0 — 21 Dec 2026
- Several notifications in a row: when more arrive at once, the island shows “1 of 3”. Swipe left for older ones, right to go back to newer ones. Swiping up closes just that one and shows the next. → Overview
- When a new notification arrives while the island is already showing something, it briefly wobbles so you notice. → Overview
- Music app buttons in the expanded player: for example shuffle and like (heart) in Spotify. It shows what the app itself offers. Turn it off in the Music player card. → Look
- Volume in the island: the volume buttons show a bar right in the island instead of the system panel, drag it to fine-tune the volume. In the camera, during calls and on the lock screen the system panel stays. Off by default. → Features
- Overview has a card with tips on controlling the island. Show the next tip with a button, or hide them for good. → Overview
- Before you set up the accessibility service, the app briefly explains what it needs it for and what it doesn't do with it (it doesn't read the screen, stores and sends nothing). → Overview
- Fix: option buttons (for example the player background) are now equally tall and in one row. Before, an option with a longer name sat lower. → Look

## 1.17.1 — 21 Dec 2026
- New Restore the original look button in the Music player card: one tap resets the skin, album art shape, background and logo. It only shows when something is changed. → Look

## 1.17.0 — 21 Dec 2026
- Choose the music player look in the new Music player card. Every change shows right away in the island, and Show preview opens it any time. → Look
- Three new skins: Retro (a green display with the time, scrolling song title, bar visualiser and raised buttons like 90s players), Cassette (the reels spin while playing and the tape winds during the song) and Vinyl (a turntable, the record with the album art in the middle spins and the tonearm moves towards the centre). With Vinyl the art in the small island spins too. → Look
- The original look stays as Default and can be adjusted: round album art, a background from the blurred art or in its colour, and a small music app logo in the corner of the art. → Look

## 1.16.0 — 21 Dec 2026
- Your own island gestures: choose what a tap, double tap, hold and swipe down, left or right around the camera does when the island isn't showing anything. For example the torch, pausing music, a screenshot, locking the phone or opening a favourite app. With music, notifications and other content the controls stay the same. → Features
- Short text in the small island (for example “On” for the torch) is no longer cut off, the island grows a little for it. → Overview

## 1.15.0 — 21 Dec 2026
- Verification codes: when a code arrives in a notification (SMS, e-mail, bank), the island adds a Copy button and copies the code with one tap. It recognises amounts and phone numbers and doesn't treat them as codes. → Overview
- Android 15 and later hides codes from the island. With the new Verification codes option in Advanced (Shizuku) the island unlocks them once, Shizuku only needs to run once. Codes are never stored or sent anywhere. → Features
- Without Shizuku, instead of “Sensitive notification content hidden” the island says “A verification code arrived” and Show in shade opens the notification with the code. → Overview

## 1.14.0 — 21 Dec 2026
- You can now dismiss a notification with a slow swipe up too, no flick needed. A slow swipe works wherever only a flick worked before (for example swiping down expands music). → Overview
- The edge animation can also run with music: when playback starts or the next song begins. Turn it off in Edge animation with the With music option. → Look

## 1.13.1 — 21 Dec 2026
- The Try it button for Edge animation now plays the animation right in Look. Picking a style also shows straight away how it looks. → Look

## 1.13.0 — 21 Dec 2026
- New system event Camera and microphone: when an app uses them, the island shows a green (camera) or orange (microphone) dot. Face unlock and Hey Google don't count. Music and timers take priority. → Features
- New system event Hotspot: the island briefly shows when you turn internet sharing on or off. → Features

## 1.12.0 — 21 Dec 2026
- New Edge animation: an animated edge briefly runs around the island. Choose Thor (lightning traces the island), Neon (a pulsing pink glow) or Rainbow (orbiting colours). It runs on new notifications and when charging, both can be turned off. Off by default. → Look
- Advanced (Shizuku) shows “Ready ✓” in green and below it whether Shizuku is running right now. If it isn't, that's fine, the island doesn't need it after the first permission. → Features

## 1.11.0 — 21 Dec 2026
- New Advanced (Shizuku) section at the very bottom of Features. It's only for people who use Shizuku, without it everything works as before. It shows the status in one sentence and a button leads to the next step. → Features
- With Shizuku: No double notifications. The system pop-up notifications are turned off, so you see each notification only once, in the island. When you turn the island off, the system ones come back. → Features
- With Shizuku: Keep the island running. If the system turns it off by itself, for example after an update, it turns it back on. Both features work even without Shizuku running and after a phone restart. → Features

## 1.10.0 — 21 Dec 2026
- A ringing alarm or finished timer expands the island with Snooze and Stop buttons, so you can stop it without leaving the app you're in. → Features
- New Calendar events option: a few minutes before a meeting the island shows what's coming and how soon. For online meetings (Meet, Teams, Zoom) it adds a Join button. Turn it on in Features, it asks for calendar access. → Features
- Overview has new Alarm and Meeting previews. → Overview

## 1.9.2 — 21 Dec 2026
- Phone details now also list the apps where the island should hide and the last switches between apps. When the island doesn't hide somewhere, they show why. → About

## 1.9.1 — 21 Dec 2026
- Fix: the island didn't hide in chosen apps (for example the camera or a game) because it didn't notice the app was open. Now it notices straight away, and Hide in the source app works more reliably too. → Features

## 1.9.0 — 21 Dec 2026
- Apps in the island: for each app choose whether its notifications and music or live activities may use the island, and you can make the island hide completely in it (for example in games or the camera). Apps the island showed recently are at the top, and you can search. Calls are always shown. → Features

## 1.8.0 — 21 Dec 2026
- Position and size: next to each slider there are arrows that move the island by exactly one pixel. The Default button resets the slider. → Look
- When you change the screen resolution in phone settings (for example on a Samsung Ultra), the island stays around the camera and your fine-tuning is recalculated. → Look
- Report a problem: opens a GitHub report with your phone details already filled in, just describe what happened. → About

## 1.7.0 — 21 Dec 2026
- Headphones and Bluetooth: when headphones, a speaker or a car connect, the island shows its name and the battery right away if the device reports it. On disconnect it briefly shows Disconnected. Watches, mice and keyboards are skipped. Turn it on in the Features tab, the app asks for the Bluetooth permission. → Features
- When the headphone battery drops to 20 % and then 10 %, the island lets you know. → Features
- The Try it section has a new Headphones button that shows a connection. → Overview

## 1.6.0 — 21 Dec 2026
- The app recognises which phone it runs on: Pixel 8 to 11 and Samsung Galaxy S22 to S26. Overview shows whether the phone has been tested. → Overview
- Phone details: copy or send them with one button in Diagnostics. They help tune the island for more models. → About
- On phones that put background apps to sleep (for example Samsung), there's a new Running in the background row and the setup guide recommends it at the end. → Overview
- If the phone hasn't been tested yet, position and size has a link to send the details. → Look

## 1.5.0 — 21 Dec 2026
- First-run setup guide: step by step it allows what the island needs and helps place it around the camera. Run it again any time with Run the setup guide again. → About
- After an update a What's new window appears. The link under a change opens the tab where you'll find it, and that tab has a dot until you open it.

## 1.4.0 — 21 Dec 2026
- Settings are split into four tabs at the bottom: Overview, Features, Look and About, so there's no long scrolling. The Back button returns to Overview.
- Keep screen on: in the Features tab choose the length (5 min, 15 min, 30 min, 1 h or no limit) and see how much time is left. The Stop button ends it straight away. → Features
- The colour-highlighted island for calibration only shows in the Look tab, elsewhere the island behaves normally. → Look
- The tip about restricted settings hides once everything is allowed.

## 1.3.0 — 21 Dec 2026
- System events have their own screen: choose which ones you want to see and show them all in the island with a button. → Features
- New events: Do Not Disturb, airplane mode, battery charged, charger unplugged, Wi-Fi, VPN and a finished app install or update (handy with Obtainium). Wi-Fi, VPN and apps start off so the island doesn't disturb needlessly.
- Keep screen on: a new Quick Settings tile keeps the screen on. Each tap extends the time (5 min, 15 min, 30 min, 1 h, no limit), the island shows a countdown and a tap on it stops it. → Features
- Charging shows when the battery will be full, if the phone can estimate it.
- New On the lock screen option: the island with music and timers before unlocking, or only after. → Look
- New Timing section: how long a notification stays visible and how soon the expanded island closes itself (or never). → Look
- Longer texts for system events no longer slide under the camera, the island widens for them.

## 1.2.1 — 20 Dec 2026
- New About section: version number, GitHub link, bug reports and what's new in each version.
- The description of changes is now also added to GitHub releases, so Obtainium shows it with the update.

## 1.2.0 — 20 Dec 2026
- Live activities: timers and stopwatches with a countdown, navigation with an arrow and distance, downloads and deliveries with a progress ring. Tap to expand the text, progress and the app's buttons.
- Torch: while it's on, it's visible in the island and a tap turns it off.
- Ringer mode changes (ring, vibrate, silent) and a low battery alert at 20, 10 and 5 %.
- A wavy timeline for music, it straightens when paused.
- Flick left or right on the small music island to skip a song.
- Calibration: in settings the island is tinted see-through and the camera shows through it, dragging the width shows a compact preview.
- New Timer and Download tests, diagnostics list the running live activities.

## 1.1.0 — 20 Dec 2026
- Fixed a brief shift of the island to the left during the animation.
- Music shows again after returning from a music app (for example Spotify) to the home screen.
- A main switch in the app and an Island tile in Quick Settings.
- A Diagnostics section in settings.

## 1.0.0 — 20 Dec 2026
- First version: a black island around the camera with springy animations.
- Music: album art and equalizer, when expanded the title, artist, timeline and controls.
- Notifications with action buttons, incoming and ongoing calls, charging.
- Automatic camera detection and position and size calibration.
- Hiding during full-screen videos and games and in the app that is currently playing.
