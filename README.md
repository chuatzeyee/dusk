# Dusk

A keyboard-first home screen for the Unihertz Titan 2.

Dusk replaces the stock launcher with a quiet screen: the time, a few apps as words, and a slow moving picture drawn in characters. Typing anywhere searches. Swiping sideways opens two built-in screens, one for coding sessions running on a server and one for Home Assistant.

It is a personal project, built for one phone and one person's habits. It is not on the Play Store.

| | | |
|---|---|---|
| ![Home with the aurora scene](docs/screenshots/home-aurora.png) | ![Home with the Fuji scene](docs/screenshots/home-fuji.png) | ![Home with glance lines](docs/screenshots/home-glances.png) |
| ![Hold the home screen](docs/screenshots/home-menu.png) | ![Background picker](docs/screenshots/background-picker.png) | ![All apps with the letter strip](docs/screenshots/apps.png) |
| ![Sessions](docs/screenshots/sessions.png) | ![Home Assistant](docs/screenshots/home-assistant.png) | ![Settings](docs/screenshots/settings.png) |

The pictures in this file are drawn from the app's own code by its screenshot tests, at the Titan 2's screen size, with made-up sample data. They show headlines in Canela, which is not included here (see [Fonts](#fonts)).

## Contents

- [What it does](#what-it-does)
- [Install](#install)
- [Getting around](#getting-around)
- [The home screen](#the-home-screen)
- [Scenes](#scenes)
- [Sessions](#sessions)
- [Home Assistant](#home-assistant)
- [Settings](#settings)
- [Permissions and network use](#permissions-and-network-use)
- [Building and testing](#building-and-testing)
- [Project layout](#project-layout)
- [Known limits](#known-limits)
- [Credits and licences](#credits-and-licences)

## What it does

- **A home screen made of type.** Date, clock, a few lines about what is happening now, and favourite apps as words.
- **Live scenes.** Fifteen animated pictures drawn in characters, behind the text or in a window on the right.
- **Search by typing.** Any letter key starts a search across apps, contacts and settings pages. It also starts timers, sets alarms and keeps notes.
- **Key shortcuts.** Hold a letter to open the app assigned to it.
- **Glances.** Weather, rain on the way, bus arrivals, a running timer, notes, the next calendar event, reading time, screen time, music controls and a news ticker. Each shows only when it has something to say.
- **Sessions.** See which tmux sessions on a server are waiting for an answer, answer them, open a terminal, and start new sessions by browsing folders.
- **Home Assistant.** A dashboard of rooms, lights, climate, media and routines, with a few pinned tiles on the home screen.
- **Settings for everything.** Eight groups, with switches and pick lists, and a backup to a file.

## Install

There is no release build. Build the debug APK (see [Building and testing](#building-and-testing)) and install it from a computer:

```
adb install -r launcher/app/build/outputs/apk/debug/app-debug.apk
```

Installing with `adb` matters. Android blocks accessibility, notification access and usage access for apps installed by tapping an APK on the phone, and three optional features need those. Apps installed with `adb` are not blocked. If you installed another way, Dusk walks you through lifting the block in Settings, System, Special access.

Then make Dusk the home app. The first-run walkthrough offers this on its last card, and it is also under Settings, System, Home app.

## Getting around

| Do this | And this happens |
|---|---|
| Type a letter or digit | Search opens with that character |
| Enter in search | Opens the top result |
| Alt and Enter in search | Searches the web for what you typed |
| Hold a letter you have assigned | Opens that app |
| Swipe up | All apps |
| Swipe down | The phone's own notification shade |
| Swipe left | Sessions |
| Swipe right | Home Assistant |
| Swipe back the way you came | Home |
| Double tap | Lock the screen |
| Two finger tap | Scene on or off |
| Hold the home screen | The home menu |
| Hold an app | That app's menu |
| Back | Up one level, then home |

Every gesture can be pointed at something else, or at nothing, in Settings, Keys and gestures.

Search understands a few things besides names:

| Type | To |
|---|---|
| `5m`, `25 min`, `2 hours` | Start a timer |
| `alarm 7:30` | Set an alarm |
| `. buy filters` | Keep a note (a full stop, then the note) |

## The home screen

![Home with a docked music player](docs/screenshots/home-music.png)

From the top:

- **Date and status icons.** The system status bar is hidden by default. In its place are small icons for the connection, silent or vibrate, do not disturb, the next alarm, VPN and Bluetooth. Tapping one opens the phone's own switch for it. Each icon can be turned off, and the status bar can be brought back.
- **Clock.** Tap it for the clock app.
- **Lines.** Up to five, most pressing first. Tap one to open what it is about.
- **Favourites.** Up to eight apps as words. They move to two columns, then shrink, before any is dropped.
- **Figures.** Battery, unread notifications, next event time, screen time today.
- **A strip along the bottom.** The news ticker, or the music player while something is playing.

The lines and what they need:

| Line | Example | Needs |
|---|---|---|
| Timer | Timer, 4:59 | Nothing. The phone's clock app does the ringing |
| Rain | Thundery showers before 16:30 | Weather on, and a place in Singapore |
| Weather | 31°, thundery showers | A place. Tap for the hours and days ahead |
| Sessions | Deckie, 2 need you | A server set up in Sessions |
| Home | Home, 3 lights on | Home Assistant set up |
| Reading | ReadEra, 25 min today | Usage access |
| Next event | Standup, 14:30 | Calendar permission. Tap for the agenda |
| Bus | Bus 14 in 3 min, 151 in 7 min | One to three stop codes (Singapore) |
| Note | Buy filters, and 1 more | Nothing. Tap for the list |

Holding the home screen opens a menu of buttons: background, add apps, arrange favourites, scene size, news, torch, timer, quick settings, all apps and settings.

![The forecast card](docs/screenshots/home-weather.png)

Holding an app, on the home screen or in the list, offers rename, pin, assign a key, hide, app info and uninstall.

![An app's menu](docs/screenshots/app-menu.png)

The app list has a fixed strip of letters down the right edge. Touch or drag along it and the list jumps to that letter, with the letter under your finger enlarged.

There are two themes, Nightfall (dark) and Paper (light), and a choice of accent colour.

![The Paper theme](docs/screenshots/home-paper.png)

## Scenes

A scene is a function from a time to a grid of characters, so it never repeats on a loop boundary and costs nothing to store. Scenes are drawn only while the home screen is showing, at 15, 30 or 60 frames a second, and hold still when the phone is in battery saver or has animations turned off.

![Choosing a background](docs/screenshots/background-picker.png)

| Scene | Notes |
|---|---|
| Aurora lake | Full colour |
| Rainy city, Harbour, Corridor, Singapore skyline | Drawn in the theme's colours, so they work in both themes |
| Northern lights, Supertree Grove, Neon city rain, Digital rain, Moonlit sea, Campfire under stars, Fuji dawn lake, Synthwave grid, Firefly meadow, Victoria Harbour junk | Ported from [ASCII Magic](https://www.ascii-magic.com)'s MIT-licensed library |

A scene can fill the screen behind the text, shaded on the left so words stay readable, or sit in a window on the right third. Brightness, tint, detail and frame rate are adjustable, and the scene can change through the day.

| | |
|---|---|
| ![Harbour junk scene](docs/screenshots/home-harbour-junk.png) | ![Scene in a window](docs/screenshots/home-third.png) |

## Sessions

Sessions watches tmux sessions on a server over SSH. It is built for long-running command line assistants such as Claude Code, which stop and ask before they act: the screen shows which sessions are waiting, with the question and its answers as buttons.

| | | |
|---|---|---|
| ![Session cards](docs/screenshots/sessions.png) | ![Choosing a folder](docs/screenshots/sessions-new-folder.png) | ![Naming a new session](docs/screenshots/sessions-new-start.png) |

- Sessions that need you come first, as a large card. The rest are small cards with a status mark, the folder and how long since anything changed.
- Open a session for a full terminal.
- Start a new session by browsing the server's folders as tiles, then choosing a name and whether to start Claude or a plain shell.
- With background watch on, a notification arrives when a session starts waiting.

### Connecting to a server

The quick way is a setup file. On the server, as the user the phone should log in as:

```
launcher/tools/make-setup-file.sh dusk-setup.json
```

This creates a new key for the phone, adds its public half to `~/.ssh/authorized_keys`, and writes one file holding the address, the login name, the server's host key and the private key. Get the file onto the phone, for example:

```
adb push dusk-setup.json /sdcard/Download/
```

Then open Sessions, choose "I have a setup file" and pick it. The server's host key is pinned from the file, so there is no trust question and a different server is refused.

The file contains a private key. Delete it from the phone (Dusk offers to), from the computer and from the server once the phone is connected. To take the phone's access away, delete the line the script reported from `authorized_keys`.

The other way is by hand: type the address and login name, and Dusk makes a key and shows the line to add on the server.

The folder browser needs GNU `find` on the server, so it works on Linux and not on macOS or BusyBox hosts.

## Home Assistant

| | | |
|---|---|---|
| ![Overview](docs/screenshots/home-assistant.png) | ![A room](docs/screenshots/home-assistant-room.png) | ![Climate](docs/screenshots/home-assistant-climate.png) |

- **Overview.** Who is home, routines as buttons, anything that needs attention, then rooms.
- **Rooms.** Tiles grouped under lights, plugs and switches, air, doors and blinds, media, cameras and readings. A lit light is filled, with a brightness bar to drag. Climate has a large figure with minus and plus. Locks ask before unlocking.
- **Pins.** Up to three pinned tiles appear as a row on the home screen.
- **Typing filters** everything on the page.

Rooms come from the server, not from anything built into the app. If the server follows the DonkeyHome conventions (`script.routine_*`, `input_select.house_mode`), its routines and house mode are shown first; otherwise scenes take their place.

### Connecting

| | |
|---|---|
| ![Finding the server](docs/screenshots/home-assistant-setup.png) | ![Signing in](docs/screenshots/home-assistant-sign-in.png) |

Open the screen and Dusk looks for Home Assistant on the Wi-Fi: by its network announcement, at the usual addresses on ports 80 and 8123, and, if asked to look harder, across the 256 addresses around the phone. Then sign in with your Home Assistant name and password, with a two-step code if the account uses one. A long-lived access token works too, behind "Use an access token instead".

Listing rooms needs an administrator account. With any other account everything is listed together.

## Settings

| | | |
|---|---|---|
| ![Settings](docs/screenshots/settings.png) | ![Gestures](docs/screenshots/settings-gestures.png) | ![A pick list](docs/screenshots/settings-chooser.png) |

Settings are in eight groups: Look, Scene, Home screen, News, Apps and search, Keys and gestures, Sessions and home, System.

All settings, favourites, key shortcuts and notes can be exported to a JSON file and imported again from Settings, System. An import from another phone drops references to apps that are not installed.

## Permissions and network use

Nothing optional is asked for until its feature is turned on, and refusing leaves that feature off and the rest working.

| Permission or access | Used for | Asked when |
|---|---|---|
| Calendar | Next event line and agenda | The line is turned on |
| Contacts | Contacts in search | Turned on in settings |
| Usage access | Reading time and screen time | Either is turned on |
| Notification access | Unread count and music controls | Either is turned on |
| Accessibility service | Locking the screen from a gesture. It reads nothing on screen | The gesture is chosen |
| Internet | The features in the next table | Installed with the app |
| Set alarm | Handing timers and alarms to the clock app | Installed with the app |

Dusk has no account, no analytics and no server of its own. It contacts these, and only when the feature is on:

| Feature | Contacts | Sends |
|---|---|---|
| Weather | Open-Meteo | The coordinates of the place you chose |
| Rain | data.gov.sg (NEA two-hour forecast) | Nothing about you |
| Bus arrivals | arrivelah, a community mirror of LTA's arrival data | The stop codes you saved |
| News ticker | The feeds you choose | Nothing about you |
| Sessions | Your server, over SSH | What you type into it |
| Home Assistant | Your Home Assistant | Your sign-in and what you tap |

The weather place is a town you pick, guessed at first from the phone's time zone. The phone's location is never read.

Plain http is allowed, because a Home Assistant at home is usually reached at a local http address. Secrets (the SSH key, the Home Assistant sign-in) are stored encrypted with a key held in the Android Keystore.

## Building and testing

You need JDK 17 or newer and the Android SDK with platform 37. Put the SDK path in `launcher/local.properties`:

```
sdk.dir=/path/to/android-sdk
```

Then, from `launcher/`:

```
./gradlew :app:assembleDebug            # the APK
./gradlew test                          # every unit test
./gradlew :scene:test                   # just the scenes
./gradlew :app:testDebugUnitTest        # the launcher, including screenshot tests
```

The screenshot tests draw the real screens to PNG files with Robolectric and Roborazzi, at 1440 by 1440 pixels and the Titan 2's density. They write to `app/build/shots`, `deck/build/shots` and `ha/build/shots`. The scene tests also write a text and HTML preview of every scene to `scene/build`.

### Fonts

The interface uses Google Sans and IBM Plex Mono, both included under the Open Font Licence. Headlines are set in Canela, a commercial typeface that is not included. Without it the system serif is used. To use your own copy, put `canela-regular.ttf` and `canela-thin.ttf` in `launcher/kit/src/main/assets/fonts/`; the folder is ignored by git.

## Project layout

```
launcher/
  app/      the home screen, search, app list, settings and the glance widgets
  kit/      the shared look: colours, type, the text component and the design canvas
  scene/    the scenes, in plain Kotlin with no Android code
  deck/     the Sessions screen
  ha/       the Home Assistant screen
  tools/    make-setup-file.sh
android/    Deckie, the standalone app whose SSH and tmux engine the Sessions screen reuses
docs/       screenshots
```

`deck` compiles Deckie's sources from `android/` directly; nothing is copied. Deckie still builds as an app by itself.

Some things worth knowing before changing the code:

- **The design canvas.** The Titan 2 reports about 720 dp across its 1440 pixels. Every screen is laid out on a canvas 480 units wide and scaled to fit, so a size in the code is a 480th of the screen width (`DesignCanvas` in `kit`).
- **Line heights.** Compose trims a single line's extra line height by default. Rows here are sized by line height, so the shared text component keeps it (`FULL_LINE`).
- **Scenes are pure.** `Scene.frame(grid, t)` must give the same frame for the same time. That is what makes them testable and stops them drifting.
- **Settings are one object.** `Settings` is a serialisable data class that is also the backup format, so every field needs a default.

## Known limits

- Built and tuned for one device. Other screens will work but have not been looked at.
- Android does not let a launcher switch Wi-Fi or Bluetooth, so the status icons open the system's own switch.
- Rain, bus arrivals and two of the news sources are for Singapore.
- Bus arrivals depend on a community service that could go away.
- The Home Assistant screen has no weather, energy or per-subject pages, and no colour or mode controls behind a tile.
- The folder browser in Sessions needs a Linux server.
- No release signing and no update channel.

## Credits and licences

- Ten scenes are ported from [ascii-magic-art](https://www.ascii-magic.com), MIT licence, copyright 2026 ASCII Magic. The licence is in `launcher/scene/ASCII-MAGIC-LICENSE.txt`.
- Deckie includes code ported from [deckaway](https://github.com/matacoder/deckaway), MIT licence, copyright 2026 Denis Matakov. See `android/NOTICE`.
- Google Sans and IBM Plex Mono are under the SIL Open Font Licence. The licences are in `launcher/kit/src/main/res/raw/`.
- Weather data is from [Open-Meteo](https://open-meteo.com). Rain forecasts are from the National Environment Agency through data.gov.sg.
