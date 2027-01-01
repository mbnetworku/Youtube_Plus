# How YouTube-Plus.apk is built

The app is the original `YouTube Morphe_21.40.166.apk` with a few code files exchanged, our own code added and MicroG packed inside.

| Part | Where | What it is |
| --- | --- | --- |
| Our own code | `..\source\app` | Java, every function has a comment |
| First-day switches | `..\source\assets\first_day` | YouTube's own settings for the first start |
| Changed app code | `changed-code.zip` (only on the owner's PC, because it holds YouTube's code) | the folders `s9`, `s12`, `s15` (smali) |
| Help for the compiler | `stubs`, `asm`, `man` | class outlines, the tool that packs smali, the app's manifest |
| 32-bit parts | `lib32` (only on the owner's PC) | Google's own 36 library files for 32-bit devices, taken unchanged from YouTube 21.40.166. Its 64-bit libraries are identical to the ones in the app, so both belong to the same version |
| Speed list by names | `merged.txt` (in the zip) | which functions Android should prepare at install |
| How the code was changed | `how-it-was-changed` | the scripts that made most of the changes; helpful for a newer YouTube version, not needed for building |

## Publish a new version

Write the version into `Updates.java` and the news into `docs/NEWS.md`, build the app with the steps below, then run `.\publish.ps1 -Version 1.3 -Notes "What is new"`.

## Steps

Copy this folder to a place without spaces in its name, unzip `changed-code.zip` there, and copy the original app into it as `app.apk`. The tools are in `D:\Android\re2\tools`, the scripts run in Git Bash.

1. `bash build2.sh all` compiles everything and signs the app. It stops with a message when a part has an error.
2. `bash makelist.sh` puts the speed list in and signs again. This is the file to give away. It also writes the `.dm` file that `..\install-on-phone.ps1` needs.
3. `bash make32.sh ../YouTube-Plus-32bit.apk` makes the small file for 32-bit devices: without the 64-bit parts and without MicroG.

After any change in the code all steps are needed: the speed list only fits exactly the code it was made for.

With `OUT=/some/other/name` in front of a command the finished app goes there instead of `..\YouTube-Plus`.

## What the changed code files do

`classes9`

- Starts the first-day switches before anything else.
- A muted preview on Home may not start while a video page is open (it took the player away: black video, empty page).
- Without MicroG, YouTube gets "no accounts" as the answer and not an error (after an error it closed the app). The page that installs MicroG opens when the user adds an account.
- Without MicroG, YouTube's own guard over secure connections is not installed, because it blocked all of them and no video could start. Android's normal secure connections with all certificate checks are used.
- Puts our tabs into Home and our row over YouTube's row of tabs. A tab whose answer is a whole small page (Subs) shows the list inside that page. Back goes to the tab "Home" first.

`classes12`

- Starts our own code, cards, buttons under the video, channel lists, sign-in, and tells our code when YouTube refuses the pass.
- Leaves the app's icon alone when it is already the right one (Android closed the app for that on the first day).
- Does not ask for MicroG at the start. The code that fetches videos shows no messages.
- The narrow font of the video's title.
- Home keeps its tabs when the app was opened by a link (`DisableAutoFeedRefreshPatch$TabsBarState`). This is a changed copy of a class of `classes14`: Android takes the first one it finds.

`classes15`

- The bottom bar (sliding highlight, frosted look), menus, no "Restart required" window.
- No numbers under like and dislike. Fetching a video waits when the internet is away for a moment, and asks again.

`classes17` is our own code from `..\source`.

## With and without MicroG

The app opens and plays without MicroG. MicroG is packed inside as an installer and is only installed when the user adds a Google account. With it the videos are fetched with YouTube's pass, without it in a second way (`KeepPlaying.java` chooses at every start).

MicroG's file `libpot.so` makes that pass. Its own notice allows it only in official Morphe releases, so do not copy it into this app.
