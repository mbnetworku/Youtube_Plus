# How it works

YouTube Plus is the YouTube app with some of its code changed and our own code added.

## The folders

| Folder | What is inside |
| --- | --- |
| [`source/app/local/design`](../source/app/local/design) | Our own pages and buttons. **Start here** |
| [`source/app/morphe`](../source/app/morphe) | Downloading videos, and changed parts of the base |
| [`source/assets`](../source/assets) | Settings for the first start, and licences |
| [`library/jump3r`](../library/jump3r) | Makes MP3 files |
| [`build`](../build) | The scripts that make the app file |
| [`pictures`](../pictures) | Pictures for the start page |

## Which file does what

| Part of the app | Files in `source/app/local/design` |
| --- | --- |
| Tabs at the top of Home | `TopRow`, `TopTabs`, `TopSheets` |
| The page "More" | `MorePage` |
| Bottom bar choice | `BarChoice` |
| Choosing what to download | `DownloadSheet`, `SizeChips`, `DownloadIcon`, `DownloadService` |
| The page "Downloads" | `DownloadsPage`, `FileRow`, `JobCard`, `FileSheets`, `SavedFiles` |
| Playing saved files | `SavedPlayer`, `Playback`, `PlayService`, `PlayingBar` |
| Making MP3 and video files | `Mp3`, `Mp3Writer`, `Opus`, `Mp4Joiner`, `WebmJoiner` |
| Google sign-in | `SignInScreen`, `GooglePage`, `Accounts`, `GoogleKeys`, `Safe` |
| Keeping videos playing | `KeepPlaying`, `Internet` |
| Telling about a newer version | `Updates`, `UpdateNote` |
| The light version for 32-bit devices | `Light` |
| Preparing the code so that the app starts faster | `Faster` |
| First start and our settings | `FirstDay`, `Setup` |

Each function has a comment that says what it does.

## From code to an update

1. The scripts in `build` turn the code into `YouTube-Plus.apk` and the smaller `YouTube-Plus-32bit.apk` on the owner's PC.
2. The owner's PC checks that the app is signed with the right key.
3. It sends the code and the app file to the owner's private repository.
4. It sends the code and the new version number to the public repository.
5. The app reads that number twice a day at most. When there is a newer version, it shows a message once ("Update" or "Later"), a red dot beside "More" and the line "Update ready". The files for this are `Updates` and `UpdateNote`.

The signing key, its password and Google's own code are never stored here.
