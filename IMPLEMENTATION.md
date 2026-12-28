# Still There – implementation notes

Still There is an Android app for one job: walk down a street and bring the shops, restaurants
and other points of interest (POIs) on OpenStreetMap up to date. This file records everything
that has been built and why, in enough detail to write the same app for iOS without reading the
Kotlin first.

**Keep this file current.** Every change of behaviour, rule, constant or data format goes in the
section it belongs to, and gets one line in the [change log](#change-log) at the end.

Contents:
[What the app does](#what-the-app-does) ·
[Building and running](#building-and-running) ·
[How the code is organised](#how-the-code-is-organised) ·
[Screens](#screens) ·
[App icon](#app-icon) ·
[What counts as a POI](#what-counts-as-a-poi) ·
[Removing a POI](#removing-a-poi) ·
[Adding and moving a POI](#adding-and-moving-a-poi) ·
[Check dates](#check-dates) ·
[Cuisine](#cuisine) ·
[Opening hours](#opening-hours) ·
[Links and QR codes](#links-and-qr-codes) ·
[Name suggestions](#name-suggestions) ·
[OpenStreetMap data](#openstreetmap-data) ·
[OpenStreetMap login](#openstreetmap-login) ·
[Map](#map) ·
[POI icons](#poi-icons) ·
[Location](#location) ·
[Survey](#survey) ·
[Update check](#update-check) ·
[Tests](#tests) ·
[What has been verified](#what-has-been-verified) ·
[Not done](#not-done) ·
[Porting to iOS](#porting-to-ios) ·
[Credits and licences](#credits-and-licences) ·
[Change log](#change-log)

## What the app does

The app combines ideas for surveying on foot and leaves the rest out.

| Wanted | Taken from | Where it is described |
|---|---|---|
| A map of where I am, with every POI on it as a marker with its name; a tap selects one | This app | [Screens](#screens), [What counts as a POI](#what-counts-as-a-poi) |
| A marker that shows what kind of place it is: a fork and knife for a restaurant | CoMaps, whose icons and whose choice of an icon for a tag are taken over | [POI icons](#poi-icons) |
| Confirming that a POI is still there by updating `check_date` | This app | [Check dates](#check-dates) |
| Entering opening hours as days plus time ranges, through three short dialogs | This app | [Opening hours](#opening-hours) |
| Typing a name and getting the brand's tags from the name-suggestion-index | This app | [Name suggestions](#name-suggestions) |

Four things were added afterwards: choosing the `cuisine` of a place that serves food with a
few taps ([Cuisine](#cuisine)); removing a POI of which nothing is left
([Removing a POI](#removing-a-poi));
scanning the QR code a place has on its door or tables – or pasting a link copied in another
app – to add its website, menu or
social-media page ([Links and QR codes](#links-and-qr-codes)); and adding a POI that is missing on the map or moving one that is in the wrong place,
by dragging the map under a pin ([Adding and moving a POI](#adding-and-moving-a-poi)).

Edits are stored on the phone and uploaded together, in one changeset, when the user asks.

An OpenStreetMap account is needed only to upload: the app is used without one, and the upload
dialog and the menu offer the login ([Logging in](#logging-in)). It cannot be used without the
GPS, though: the precise location has to be allowed and the phone's location switched on
([The GPS gate](#the-gps-gate)). Once past that, the data of the place the user is at is fetched without asking
([Download](#download)).

Beside the editing, and only once the user has switched that on, the app records the cell towers and
Wi-Fi networks along the way for two public location databases, BeaconDB and (with an access
token) OpenCelliD ([Survey](#survey)). Like the GPS, that runs only while the app is on screen.

At its first start the app asks for one thing, the location. Whatever else it asks comes when
it is needed, or after days of use: see
[What the app asks, and when](#what-the-app-asks-and-when).

The app edits tags, adds POIs as nodes, moves nodes that nothing else is attached to, and removes
POIs that are gone. It never changes the shape of a way or a relation (see [Not done](#not-done)).

## Building and running

| | |
|---|---|
| Project | Android Studio project, one module `app`, Kotlin + Jetpack Compose |
| Toolchain | Android Gradle Plugin 9.5.3 (its built-in Kotlin, 2.2.10), Gradle 9.6.0, compile/target SDK 37, minimum SDK 35 |
| Application id | `io.github.tbo47.stillthere` (also the Kotlin package and the `namespace`) |
| Version | `0.5` (`versionName` in `app/build.gradle.kts`; it ends up in the changeset tag `created_by` and in the User-Agent), `versionCode` 5 |

From a terminal, Gradle needs a JDK; the one bundled with Android Studio works:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # unit tests, no device needed
```

Four optional lines in `local.properties` (which is not under version control) configure the
build:

```properties
osm.oauth.clientId=<client id of your OAuth 2 application>   # without it the app cannot log in
osm.server=dev                                               # use the OSM sandbox instead of the live server
nsi.source=~/p/name-suggestion-index                         # brand data from this folder or zip, not from GitHub
nsi.python=/usr/bin/python3                                  # the Python 3 to use when "python3" is not it
```

How to get a client id is in [OpenStreetMap login](#openstreetmap-login). Four more lines,
`signing.…`, give a release build its key: see [Releases on GitHub](#releases-on-github).

The brand data is not in the repository. Every build asks GitHub whether name-suggestion-index
has changed, downloads it if it has, and converts it. A build therefore needs **Python 3** (any
version from 3.9, standard library only) and, the first time, a connection; later builds work
without one. The details are in [Where the data comes from](#where-the-data-comes-from).

Libraries, all declared in `gradle/libs.versions.toml`:

| Library | Version | Used for |
|---|---|---|
| MapLibre Native Android (`org.maplibre.gl:android-sdk`) | 13.8.0 | The map |
| OkHttp | 4.12.0 (the version MapLibre uses) | All HTTP |
| kotlinx-serialization-json | 1.9.0 | JSON, through its tree API only – no compiler plugin, no generated serializers |
| kotlinx-coroutines-android | 1.10.2 | Background work |
| AndroidX lifecycle (runtime-compose, viewmodel-compose) | 2.9.4 | View model, lifecycle events |
| AndroidX browser | 1.8.0 | Custom Tab for the login page |
| CameraX (`androidx.camera`: `camera-camera2`, `camera-lifecycle`, `camera-view`) | 1.7.0 | Camera picture and frames for the QR scanner |
| ZXing (`com.google.zxing:core`) | 3.5.4 | Reading a QR code out of a camera frame. Plain Java, no Google Play services |
| Compose BOM / Material 3 / material-icons-core | 2026.02.01 / – / 1.7.8 | UI |
| OkHttp MockWebServer (tests only) | 4.12.0 | Fake servers in unit tests |

### Releases on GitHub

`.github/workflows/apk.yml` builds the signed release APK on GitHub Actions, so that testers can
install the app without Google Play.

| Started by | What happens |
|---|---|
| Pushing a tag `v<versionName>`, for example `v0.5` | The APK is built and published as a GitHub release of that name: the file `stillthere-0.5.apk`, with notes made from the commits since the release before |
| "Run workflow" in the repository's Actions tab | The APK is built and not published |

Either way the APK and R8's `mapping.txt`, which makes a stack trace of that build readable, stay
with the run for 90 days. The run stops before building when the tag is not `v` + `versionName`,
or when one of the settings below is missing.

To release: raise `versionCode` and `versionName` in `app/build.gradle.kts`, commit, push, then

```sh
git tag v0.5
git push origin v0.5
```

**One-time setup**, in the repository's Settings → Secrets and variables → Actions:

| Kind | Name | Value |
|---|---|---|
| Variable | `OSM_CLIENT_ID` | The OAuth 2 client id, as in `local.properties` |
| Secret | `SIGNING_KEYSTORE_BASE64` | The keystore file in base64: `base64 -i release.keystore \| gh secret set SIGNING_KEYSTORE_BASE64` |
| Secret | `SIGNING_STORE_PASSWORD` | The password of the keystore |
| Secret | `SIGNING_KEY_ALIAS` | The name of the key in it |
| Secret | `SIGNING_KEY_PASSWORD` | The password of the key, when it is not that of the keystore; otherwise leave it out |

The workflow hands these to Gradle as the properties `osm.oauth.clientId`, `signing.storeFile`,
`signing.storePassword`, `signing.keyAlias` and `signing.keyPassword`. `app/build.gradle.kts`
signs the release with that key when `signing.storeFile` is set; the same four `signing.…` lines
in `local.properties` do it for `./gradlew assembleRelease` on one's own machine (the APK is then
`app/build/outputs/apk/release/app-release.apk`). Without them a release built by Gradle is
unsigned and cannot be installed. Android Studio's "Generate Signed App Bundle or APK" brings its
own key and is not affected.

The workflow also passes `update.github` with the name of the repository it runs in. That puts
the [update check](#update-check) into this APK, and into no other build.

What a tester has to know:

- The app needs Android 15 or later (`minSdk` 35). The APK is about 107 MB.
- The download is on `https://github.com/tbo47/stillthere/releases/latest`. The first time,
  Android asks whether the browser may install apps.
- Nothing installs by itself. The app says when GitHub has a newer release
  ([Update check](#update-check)); it is downloaded and installed the same way, over the old
  one, and the data on the phone stays.
- Android only accepts an update signed with the same key as the installed app, and with a
  `versionCode` that is not lower. So every release must be signed with the same keystore: lose
  it, and every tester has to uninstall first, which deletes the edits not yet uploaded.
- For the same reason the APK from GitHub and the app from Google Play cannot replace each other
  where Google signs the Play version with a key of its own (Play App Signing): one has to be
  uninstalled before the other goes on.

## How the code is organised

Everything is under `app/src/main/java/io/github/tbo47/stillthere/`, in three layers. The one
exception is the [update check](#update-check), which has the same three layers in a folder of
its own, `app/src/updateCheck/java/`, because not every build may contain it.

| Folder | What it holds | Port to iOS |
|---|---|---|
| `core/` | The rules: which objects are POIs, the kinds of place a new one can be, check dates, opening hours, cuisines, links, name suggestions, tag differences, OSM XML, and what the survey records and sends. Plain Kotlin with no Android import, fully unit-tested | Translate file by file; the unit tests give the expected results (`core/survey/` has no use on iOS, see [Porting to iOS](#porting-to-ios)) |
| `data/` | Talking to the outside: OSM API, login, SQLite, location, reading QR codes, following links, and `Repository`, which ties the first four together; in `data/survey/`, hearing cell towers and Wi-Fi networks and sending them | Same structure with URLSession, Keychain, SQLite, Core Location, AVFoundation |
| `ui/` | Compose screens and the view model | Rewrite in SwiftUI from the [Screens](#screens) section |

File by file:

| File | Role |
|---|---|
| `core/osm/OsmElement.kt` | A node, way or relation with tags. `key` is `n123` / `w123` / `r123`, the id used everywhere locally. `isMember`: a way or relation refers to it; `canBeDeleted` and `canBeMoved`: a node that is not a member; `isNew`: added by the user, id 0 or below; `newNode(position)` |
| `core/osm/Geo.kt` | `LatLon`, `BBox` (with its middle, and the box grown around it by a share of its size), haversine distance, the box around a point (1° of latitude = 111 320 m), `samePosition` and `rounded` (7 decimals, as OSM stores positions); `nearness`, the order in which the database sorts POIs around a point, and `reaches`, whether a list cut off at some distance still holds a whole view |
| `core/osm/OsmXmlParser.kt` | Streaming (SAX) parser for API responses; also finds out which objects are referred to by others |
| `core/osm/OsmXmlWriter.kt` | Request bodies for changeset and object uploads |
| `core/osm/PoiKind.kt` | [What counts as a POI](#what-counts-as-a-poi), closed/open toggle, marking as gone |
| `core/osm/CheckDate.kt` | [Check dates](#check-dates) |
| `core/osm/PoiLabel.kt` | Display name and type label derived from tags, with the table of tags that have a wording of their own; what the map writes beside a marker |
| `core/osm/HouseNumber.kt` | [House numbers](#house-numbers): which objects of a download give one, how it is written, every address once |
| `core/icons/PoiIcons.kt` | [POI icons](#poi-icons): reading the asset `map/poi_icons.json`, which icon a POI has (`nameFor`), an icon as outlines to draw (`PoiIcon`, `IconShape`, `PathStep`) |
| `core/osm/TagDiff.kt` | Pending edits as tag differences; the `Poi` type (object + pending changes, what they were based on, pending removal, pending move) and its `position` |
| `core/osm/EditMerge.kt` | Putting a pending edit onto another version of its object, and what counts as a conflict ([When somebody else changes the same POI](#when-somebody-else-changes-the-same-poi)) |
| `core/osm/ObsoleteTags.kt` | [A completely different name](#a-completely-different-name): telling it from a corrected one (`NameChange`), and which tags are then, or after a [change of type](#changing-the-kind-of-place), suspected (`ObsoleteTags`) |
| `core/types/PoiTypes.kt` | The kinds of place offered for a new POI: the list, the common choices, search, a tag typed by hand ([What kind of place](#what-kind-of-place)) |
| `core/types/TypeChange.kt` | [Changing the kind of place](#changing-the-kind-of-place): exchanging the tags that say what an object is, and telling whether it has become another kind of place |
| `core/osm/ChangesetComment.kt` | The proposed changeset comment |
| `core/sheet/PoiSheet.kt` | At which of its three stops the sheet of the selected POI belongs, and what follows when the user moves it to another ([Main screen](#main-screen)) |
| `core/osm/AutoDownload.kt` | When the data of a place is fetched without the user asking ([Download](#download)) |
| `core/osm/UploadReminder.kt` | When uploading the pending edits is suggested ([Suggesting the upload](#suggesting-the-upload)) |
| `core/hours/OpeningHours.kt` | [Opening hours](#opening-hours) model, parser, formatter |
| `core/hours/HolidayDays.kt` | Which days of the year the "Working days" dialog offers, and when ([Days of the year](#days-of-the-year)) |
| `core/hours/DayNames.kt` | Day names of a sign turned into `Mo`…`Su` ([From a photo](#from-a-photo)) |
| `core/hours/SignHours.kt` | Opening hours as a sign or an AI model writes them (`11h-13h/14h-19h`) turned into `opening_hours` syntax ([From a photo](#from-a-photo)) |
| `core/ai/SignName.kt` | A name the AI scanner read in capitals, written the way a map writes names ([A name read in capitals](#a-name-read-in-capitals)) |
| `core/cuisine/Cuisine.kt` | [Cuisine](#cuisine): value lists, labels, suggestions, search, reading and writing the tag |
| `core/links/Links.kt` | [Links and QR codes](#links-and-qr-codes): what a code or a pasted text holds, which address of a redirect chain is kept, social-network profiles, website or menu, which key |
| `core/links/TrackingParams.kt` | The query parameters that are cut off a link |
| `core/nsi/RegionIndex.kt` | Which location codes apply at a position |
| `core/nsi/NsiIndex.kt` | Brand entries valid at a position, the search over them, recognising a brand by an object's name (`match`), and how a brand writes a name that was read in capitals (`spelling`) |
| `core/nsi/NsiApply.kt` | Turning a picked brand into tag changes; completing the tags of a recognised brand, and noting a refusal |
| `core/survey/SurveyModel.kt` | A position, a cell, an access point, a scan (`Report`), and how the cells or access points of a scan are stored as JSON (`ReportJson`) |
| `core/survey/SurveyRules.kt` | [What is recorded](#what-is-recorded): which fix, cell and access point is good enough, and when the next scan is due (`ScanPacer`) |
| `core/survey/Geosubmit.kt` | The request body for BeaconDB |
| `core/survey/OpenCellIdCsv.kt` | The file for OpenCelliD; what the answers of both servers mean (`SendOutcome`, `BeaconDbAnswer`) |
| `core/survey/SurveyHints.kt` | Counting days of use; when [the invitation](#the-invitation) to switch the recording on is due (`SurveyInvite`), and when [the suggestion](#a-suggestion-for-those-who-use-the-app-often) about Android's Wi-Fi scan limit is (`ThrottleHint`) |
| `data/OsmServer.kt` | Server URLs (live / sandbox), app name, User-Agent, OAuth constants |
| `data/OsmApi.kt` | Blocking OSM API client |
| `data/AuthStore.kt` | OAuth 2 login, token storage |
| `data/PoiStore.kt` | SQLite database |
| `data/Uploader.kt` | The upload itself: one changeset, object by object, conflict handling, removals, new objects, moves. No Android import, so it is unit-tested against a fake server |
| `data/Repository.kt` | Download, the POIs of the part of the map in view (`inView`), save, add, remove, comparing an edit with the server, starting an upload, loading the brand index, country of a position |
| `data/LocationSource.kt` | Device position: the best fix of all providers, and the satellite fixes on their own |
| `data/GpsNeed.kt` | What still keeps the app from an exact position: the permission, its precise form, or the phone's switch |
| `data/survey/SurveySettings.kt` | The settings of the survey (preferences file `survey`) |
| `data/survey/SurveyCollector.kt` | Asks Android for cell towers and Wi-Fi networks at each satellite fix and turns the answers into scans |
| `data/survey/SurveyStore.kt` | [The queue](#the-queue) of scans and [the networks of the day](#the-networks-of-the-day), `survey.db` |
| `data/survey/SurveyUploader.kt` | [Sending](#sending) the queue to BeaconDB and OpenCelliD. No Android import, so it is unit-tested against a fake server |
| `data/survey/SurveyController.kt` | What the rest of the app talks to: recording while the app is on screen, the pause, storing a scan, deciding when to send, the status |
| `data/ai/AiSettings.kt` | The three ways of reading a sign (`AiMethod`) and the settings of the AI scanner (preferences file `ai`) |
| `data/ai/ClaudeClient.kt` | The request that sends a photo to Anthropic's Messages API, and the check of a key before it is stored (`checkKey`, see [AI settings dialog](#ai-settings-dialog)) |
| `data/ai/PoiAiExtractor.kt` | Reads a photo with the method the user chose; hands the key check on |
| `data/QrDecoder.kt` | Finds a QR code in a greyscale picture (ZXing with the app's settings). No Android import |
| `data/LinkResolver.kt` | Follows the redirects of a link with `HEAD` requests. No Android import |
| `StillThereApp.kt` | Application class; creates the objects above once (`AppContainer`) |
| `MainActivity.kt` | The only activity: login redirect, the main screen, and over it what the editor opens across the whole screen (`EditorOverlays`: the type chooser and the QR scanner), the QR scan started from the preview (`PreviewScanHost`), permissions |
| `ui/MainViewModel.kt` | State of the main screen, all user actions, the placing mode (`Placement`, `MapCamera`, `MapFocus`) |
| `ui/MainScreen.kt` | Map, buttons, the sheet of the selected POI – its preview and, pulled up, the editor –, the status line; the pin and the panel of the placing mode |
| `ui/MapPane.kt` | The MapLibre view: style, markers and how they are drawn (`markerBitmap`), the names beside them, the pin of the selected POI, taps, what it reports about its camera (`MapCallbacks`) |
| `ui/TypeChooser.kt` | "What is it?" for a POI that is being added or gets another kind of place |
| `ui/EditorSession.kt` | State of one open POI editor: tags, the last change of type (`TypePick`), why tags are suspected (`ObsoleteReason`), position, where the adding of a scanned or pasted link stands (`ScanState`, `LinkSource`) |
| `ui/EditorScreen.kt` | The POI editor, the delete and discard confirmations; `EditorOverlays` |
| `ui/CuisineEditor.kt` | The cuisine chips and the full cuisine list |
| `ui/OpeningHoursEditor.kt` | The opening-hours rows and dialogs |
| `ui/LinksEditor.kt` | The link rows, the buttons "Scan QR code" and "Paste link" (which reads the clipboard) and the dialogs that follow either |
| `ui/ObsoleteTagsUi.kt` | The box and the dialog that offer to remove the previous business's tags |
| `ui/QrScanner.kt` | The camera screen: permission, live picture, handing frames to `QrDecoder` |
| `ui/Dialogs.kt` | Upload dialog, menu dialog, the login offer they share (`LoginOffer`), `formatDistance` |
| `ui/ConflictDialog.kt` | The question which of two versions of a POI is right |
| `ui/GpsGate.kt` | The dialog that covers everything until the GPS can be used ([The GPS gate](#the-gps-gate)) |
| `ui/SurveyUi.kt` | The button in the corner of the map, the invitation, the suggestion, the line in the menu, and the "Cell towers and Wi-Fi" dialog ([Survey](#survey)) |
| `ui/AiScanUi.kt` | The AI scanner: the [dialog](#ai-settings-dialog) that chooses the method and takes the Claude key, the camera, the review of what was read |
| `core/update/AppUpdate.kt` (in `app/src/updateCheck/java/…`) | The rules of the update check: when GitHub is asked, which version is later, what its answer means ([Update check](#update-check)). No Android import |
| `data/Updates.kt` (same folder) | Asks GitHub for the latest release and keeps the answer |
| `ui/UpdateUi.kt` (same folder) | `UpdateHost`, which starts the check and shows the offer, and `UpdateMenuLine` |
| `data/Updates.kt`, `ui/UpdateUi.kt` (in `app/src/noUpdateCheck/java/…`) | Empty stand-ins for the two above, compiled into a release that must not contain the check |
| `tools/build_nsi.py` | Converts name-suggestion-index into the two brand files; run by the build |
| `tools/build_map_style.py` | Makes the street map's style `map/bright.json` from OpenFreeMap's; run by hand ([Map](#map)) |
| `tools/build_poi_icons.py` | Makes the icons of the markers, `map/poi_icons.json`, from a copy of CoMaps; run by hand ([POI icons](#poi-icons)) |
| `app/build.gradle.kts` | Besides the usual: the tasks `fetchNsi`, `fetchBorders` and `generateNsi` that download and convert the brand data, the key of a release built outside Android Studio, and which of the two update-check folders a build is compiled from |
| `.github/workflows/apk.yml` | Builds the signed APK on GitHub and publishes it as a release ([Releases on GitHub](#releases-on-github)) |

The editor is the upper stop of the sheet on the main screen rather than a screen that is
navigated to, so the map view stays alive underneath and comes back instantly. The type chooser
and the QR scanner are drawn over everything for the same reason. It is also what lets the
editor step aside for a moment – the sheet goes out of sight – while its POI gets a new position
on the map.

## Screens

### What the app asks, and when

Nobody is to be met by a row of questions. **At the first start there is one: Android's
question about the location**, which the app cannot do without ([The GPS gate](#the-gps-gate)).
Then the map shows. Everything else waits for its occasion:

| What | When | Described under |
|---|---|---|
| The location: Android's question, and the dialog of the gate if the answer was not the precise location | First start, and whenever it is missing later | [The GPS gate](#the-gps-gate) |
| The camera: Android's question | The first time the QR scanner or the AI scanner opens its camera | [The scanner](#the-scanner) |
| Which AI reads signs | The first tap on an AI button | [AI settings dialog](#ai-settings-dialog) |
| The OpenStreetMap login | Offered in the upload dialog and the menu, never by itself | [Logging in](#logging-in) |
| Whether to record cell towers and Wi-Fi networks | On the third day of use, then every thirty days of use while nothing is recorded | [The invitation](#the-invitation) |
| Lifting Android's limit on Wi-Fi scans | Only while Wi-Fi networks are recorded and the limit is on: three days of use after the recording was decided on, then every thirty | [A suggestion for those who use the app often](#a-suggestion-for-those-who-use-the-app-often) |
| Uploading what waits (a line in the status line, not a dialog) | More than 50 POIs with pending edits, or one that has waited over two hours | [Suggesting the upload](#suggesting-the-upload) |
| Which of two versions of a POI is right | Somebody else changed a POI the user has edited | [The question](#the-question) |
| A newer version | Only in the APK from GitHub, at most once a day | [Update check](#update-check) |

Two rules keep these apart. **What is on by default needs no question**: the AI button is
shown from the start and asks only when it is first used; the recording is off from the start
and is only ever offered. And **the two dialogs that come unasked after days of use** – the
invitation and the suggestion – are never shown together, never one right after the other
(`ThrottleHint.due` takes the day the recording was decided on), and never over something the
user is doing: `SurveyHost(active, mayAsk)` shows neither while the menu, the upload dialog,
the editor, the placing of a POI, the type chooser, the AI scanner or the question about a
conflict is open. They come as soon as that is closed.

### Logging in

There is no login screen: the app opens on the map whether an account is connected or not, and
everything but the upload works without one – downloading, confirming, editing, adding, moving
and removing POIs, the survey. Edits wait on the phone as they always do. (Until 2026-12-17 a
login screen stood in front of everything; Google Play's review cannot create accounts, and an
app that shows nothing but a login risks being rejected.)

The login is offered where it is needed, in the [upload dialog](#upload-dialog) and in the
[menu](#menu-dialog), by the same block (`LoginOffer` in `ui/Dialogs.kt`), top to bottom:

1. a sentence saying what the account is for – in the upload dialog "Your changes are saved to
   OpenStreetMap under your name. Log in to your OpenStreetMap account to upload them.", in the
   menu "Not logged in. The account is needed only to upload your changes.";
2. side by side, the button **"Log in"**, which opens the authorisation page in a browser tab
   (step 2 of [OpenStreetMap login](#openstreetmap-login)) – whoever is not logged in in that
   browser gets OpenStreetMap's own login form first, which has a "Sign Up" tab – and the
   outlined button **"Create an account"**, which opens `<web base>/user/new`, the sign-up form;
3. small print: "New to OpenStreetMap? Create the account in the browser, confirm the e-mail
   you get, then come back here and log in." The app has no way of noticing that an account
   now exists, so the user has to press "Log in" afterwards.

While the token is being fetched – the browser has come back with a code – a spinner and
"Logging in…" stand in place of the block. When that succeeds the block gives way to the name
("Logged in as …" in the upload dialog, the name and "Log out" in the menu) and the snackbar says
"Logged in as …". The dialog the user started from is still open, with its changeset comment
(kept across a recreated activity), so "Upload" is the next tap. A login that fails or that the
user refused leaves the block as it is and says why in a snackbar ("The resource owner denied the
request", "This login link does not belong to a login started here", "Login failed (HTTP 401):
…").

"Log out" in the menu forgets the account and changes nothing else: pending edits stay. An upload
the server refuses with 401 or 403 forgets the login the same way, keeps the edits, and says
"OpenStreetMap did not accept the login. Please log in again." (a long snackbar); the upload
dialog then offers the login again.

**A build without a client id** cannot log in at all (see
[OpenStreetMap login](#openstreetmap-login)). In place of the block, both dialogs show the setup
instructions in the error colour; "Upload" stays disabled.

### The GPS gate

The app cannot be used without the GPS. From the first start, a dialog covers the main screen for as long as one of these is missing (`GpsNeed`, checked in
this order, one shown at a time):

| Missing | Title | Text below the common sentence | Button |
|---|---|---|---|
| Any location permission (`PERMISSION`) | "Allow the precise location" | – | "Allow": Android's own question again |
| Only the approximate location is allowed (`PRECISE`) | "Allow the precise location" | "So far you have allowed the approximate location only, which can be more than a kilometre off." | "Allow" |
| One of these two, and Android no longer asks | "Allow the precise location" | "In the settings that open next, go to Permissions → Location, choose “Allow only while using the app” and switch on “Use precise location”. Then come back here." | "Open the settings": the page of this app (`ACTION_APPLICATION_DETAILS_SETTINGS`) |
| The location is switched off for the whole phone (`SWITCH`) | "Turn on the GPS" | "The location is switched off on this phone. Switch it on in the settings that open next, then come back here." | "Open the settings": Android's location page (`ACTION_LOCATION_SOURCE_SETTINGS`) |

The common sentence: "Still There is about the places a few steps away from you, so it works only
when it knows exactly where you are."

- **The first question comes by itself**: when the main screen first shows without the
  permission, Android's question opens at once, and the dialog only if the answer was not the
  precise location. While Android's question is open the dialog is hidden.
- **It cannot be passed.** A tap beside it does nothing. Back leaves the app (it goes to the
  background), as Back would without the dialog.
- **It goes by itself** once nothing is missing. That is looked at each time the app comes to
  the front, and whenever the phone's switch is changed (`MODE_CHANGED_ACTION`), so switching the
  location on in the quick settings is enough.
- **It comes back** when the location is switched off while the app is in use. It lies over
  what was open and closes none of it: an editor with unsaved changes is there again afterwards.
- The settings open in the app's own task, so Back there leads straight back to the app.
- **"Android no longer asks"** cannot be queried. It is concluded when a request ends without
  the permission and `shouldShowRequestPermissionRationale` was false both before and after it:
  Android says true there only between the first refusal and the second.
- "Switched on" is the phone's location switch (`LocationManager.isLocationEnabled`). Whether
  there is a fix already does not matter: indoors the app opens all the same and shows "Waiting
  for your location…".
- Until the gate is open the [survey](#survey) neither records nor asks. If the location is
  switched off later, recording stops and goes on when it is back.

The model is Every Door, which shows "Enable GPS" at its start and then opens the same Android
page. The difference is on purpose: Every Door goes on without the GPS when the user comes back
without having switched it on, this app does not.

### Main screen

The map fills the screen. Everything else lies over it: the buttons in the corners, a **sheet**
that comes up from the lower edge for the POI the user has selected, and above that only what
there is to say at the moment. From the bottom up:

1. the **sheet** of the selected POI, with a handle at its top;
2. the **status line**, over the whole width;
3. the attribution (left) and the "my location" button (right);
4. the **messages** (snackbar), above all of these, so that a message never covers the sheet.

2 to 4 are stacked: what is not there takes no room. They ride on the sheet: they move up with
it as far as its preview reaches, and the editor comes up over them. The size of the map stays
the same, so nothing moves on the map when the sheet or a line comes or goes. The
[placing mode](#choosing-a-position) is the exception: its panel is below the map, not over it.

This is how Google Maps shows a place, and what Material 3 calls a *standard bottom sheet*: a
preview at the lower edge with a drag handle, pulled up for the details, the map still usable
behind it. Until 2026-12-26 the screen worked in another way – numbered markers for the twelve
POIs nearest to the centre of the map, two dotted lines pointing at that centre, a card (the
"quick menu") for the POI nearest to it, an editor that covered the screen – see the
[change log](#change-log).

There is no list of the POIs. "The list" in this document means the POIs that have a marker.

**Which POIs are shown.** All that lie on the part of the map that is in view, up to 400:

- The map tells which area it shows (`MapCallbacks.onCameraChanged` and `onCameraIdle`). The
  POIs are read for that area with half its width and half its height added on every side
  (`LIST_MARGIN`), so a map that is dragged a little has its markers already.
- As long as the map stays within the area that was read, nothing is read again (`listed` in
  `MainViewModel`). When it leaves it, the POIs are read 200 ms later (`LIST_DELAY_MS`), one
  reading at a time, so a map on the move does not ask the database for every frame.
- **At most 400** (`MAX_MARKERS`), the nearest to the middle of the view first
  (`PoiStore.nearestIn`, sorted and cut off by the database; `Repository.inView`). That is
  enough for all of a dense street at the zoom one surveys at. Further out the markers thin
  out towards the edges, and when the ones that are left do not reach the corners of the view
  (`Geo.reaches`) the status line says "Zoom in to see all the POIs." At the BHV in Paris,
  as dense a place as there is, that line was not there at the default zoom and was there two
  zoom levels further out. A list that was cut off is not remembered as the area that was
  read.
- Before the map has told what it shows: 300 m around the list centre (`FIRST_RADIUS_M`).

The **list centre** is the device position while tracking, and the middle of the map once the
user has dragged or zoomed it. The download, the update button and the status line go by it
([Download](#download)). While tracking it follows the device only when that has moved more
than 5 m, so that not every metre walked sets all of it going. The last list centre and zoom
are remembered between runs. The initial zoom is 17. They are also where the map starts again
when the screen is rebuilt because the phone was turned, so read them at that moment, not once
at the start.

**Tracking** is on at start. Any map gesture by the user turns it off; the "my location" button
turns it back on and recentres. The button's icon shows which state it is in. This is how Every
Door behaves. Selecting a POI does not turn it off.

**"My location" also lets go of the selected POI** (`MainViewModel.onMyLocation`, since
2026-12-28): the red pin goes, and the sheet with it. Whoever asks for where they are is no
longer after that POI, and the preview would only cover the map they want to see.

- Also when tracking was already on and the map does not move: the tap still ends the selection.
- With the editor open – the button is only in reach then where the sheet is narrower than the
  screen, on a phone held sideways or a tablet – the editor closes too. With unsaved changes
  it stays and asks "Discard changes?", as it does for a tap beside the markers, and the POI
  stays selected; the map goes to the device all the same.
- Not while a position is being chosen: nothing is selected when a POI is added, and the
  editor of a POI being moved waits for the pin.

**Coming back to the app turns tracking on again.** When the app has been off the screen –
another app or the home screen was up, or the phone was locked – and shows again, the map goes
to the device and follows it, as after a tap on "my location" but with the selection left alone
(`MainViewModel.onBackOnScreen`, which calls `enableTracking` and not `onMyLocation`). Whoever takes the phone out again wants to see where they
are now, not the place the map was dragged to before it went into the pocket.

- The map goes to the last position known at once, and follows the first new fix when that
  comes ([Location](#location)): after a walk with the phone locked that is a second move.
- The zoom stays, unless the map is further out than street level, as with the button. Unlike
  with the button, the selected POI stays selected, and an open editor stays open with what
  was typed; the map moves underneath it. Somebody who looked something up in another app
  comes back to the POI they were at.
- **Not while a position is being chosen** ([Choosing a position](#choosing-a-position), the
  type chooser that follows it included): the pin stays where it was put.
- **Not when the phone is turned.** The screen is rebuilt then, but the app has not been away.
  On Android the activity notes that it left the screen in `onStop`, unless
  `isChangingConfigurations` says it is only being rebuilt (`onLeftScreen`), and asks the view
  model in `onStart`. Nothing is noted at the first start, where tracking is on anyway.
- However short the time away was. A dialog of the system over the app (a permission
  question, the notification shade) does not take it off the screen and changes nothing.

**Markers.** For every POI the icon of its kind – a fork and knife for a restaurant, a T-shirt
for a clothes shop – with its name beside it. The ring around the icon says what there is to
do: white = needs checking, light green = checked, grey = closed, yellow when nobody has edited
the POI for years. The selected POI has a red pin in place of its marker. Details in
[Map](#map) and [POI icons](#poi-icons).

**Selecting a POI.** A tap on a marker or on its name selects that POI: a red pin stands on
it, its name turns red, and the sheet comes up with its preview. A tap on another one selects
that one instead.

- The selection **ends** with a tap on the map beside all markers, with the system's back
  button, with the "my location" button (see "Tracking" above), and when the preview is pushed
  down off the screen. It also ends when a POI is being
  added, when the POI is removed, and when a download leaves nothing of it that the app shows.
- It **stays** through everything else: dragging and zooming the map, the map
  following the device, coming back to the app, aerial imagery, turning the phone – also when the POI is no longer in
  view. Its pin is drawn wherever it is (`Repository.shownPoi` reads the POI when the list no
  longer has it).
- A POI tapped where the preview is about to cover it is moved clear of it by the map
  ("Revealing the selected POI" under [Map](#map)).
- Nothing is selected by itself: not the nearest POI, and not after moving the map.
- Not in the placing mode, where the markers take no taps.

**The sheet** has three stops (`core/sheet/PoiSheet.kt`, `PoiSheet.wanted`):

| Stop | When | What it shows |
|---|---|---|
| Out of sight | No POI is selected; always in the placing mode | Nothing: it waits below the lower edge |
| Preview | A POI is selected | The handle and the preview (below), and exactly as much of itself as these are high |
| Details | The editor is open | The [editor](#poi-editor), up to the top of the screen |

It is as wide as the screen up to 640 dp and centred beyond that (Material's
`BottomSheetDefaults.SheetMaxWidth`): on a phone held sideways and on a tablet the map and its
buttons show beside it.

The sheet and the app follow each other:

- **The sheet goes where the app is.** Whenever a POI is selected, the selection ends, or the
  editor opens or closes – by a button, by back, by saving – the sheet slides to the stop in
  the table. Not before the preview has been measured: it would rise by a guess and then jump.
  And not while [the question](#the-question) about a conflict is open or the POI of the
  editor is still being read: where it belongs is not known then.
- **The app goes where the user puts the sheet.** When the finger lets go, the stop the sheet
  is heading for is what the user asked for (`PoiSheet.arriving`):

  | Let go towards | From | What happens |
  |---|---|---|
  | Details | The preview | The editor opens |
  | Preview | The editor, nothing changed in it | The editor closes |
  | Out of sight | The preview | The selection ends |
  | Out of sight | The editor, nothing changed in it | The editor closes, and the sheet stops at the preview: one push does not throw away both |
  | Preview or out of sight | The editor with changes that are not saved | The sheet springs back, and "Discard changes?" is asked (for a POI that is being added, "Discard this new POI?") |

  How far or how fast a drag has to go is the library's business (56 dp, or a fling).
- **The editor opens under the finger**, not when it lets go: once a finger has lifted the
  sheet 24 dp above its preview stop (`SheetOpenLift`), the editor is opened, so that what
  comes up is the editor and not a preview with nothing below it. Preview and editor
  cross-fade in 150 ms (`SHEET_FADE_MS`). Each stays on the sheet while it slides away from
  it, so they outlive the selection and the editor they belong to (`previewed`, `edited` in
  `MainScreen`).
- **The handle** is a bar of 32 × 4 dp (`onSurfaceVariant` at 40 %) in the middle of the
  sheet's top, in a touch area of 96 × 24 dp. A drag may start anywhere on the sheet. **A tap
  on the handle** does what a drag would: from the preview to the editor, from the editor back
  to the preview, with the question first when there are changes. It is there for whoever
  cannot drag; screen readers announce it as "Show the details" / "Close the details". (The
  library's own handle would send an expanded sheet out of sight on a tap.)
- **Back** from the preview ends the selection; from the editor it closes the editor, which
  asks first when there are changes, and the preview is there again.
- **Scrolling in the editor.** The form scrolls inside the sheet. Pulled further down at its
  top it takes the sheet along, to the preview, as long as nothing was changed. With changes
  that are not saved the form keeps what is left of the scroll to itself (`keepScroll` in
  `EditorScreen`): otherwise every scroll back to the top would end in the question. The
  handle still moves the sheet then, and asks.
- **The keyboard** pushes the editor's bottom button up, as before; the sheet stays where it
  is.
- On a wide screen the map beside the open editor still takes taps. A tap on another POI or
  beside all of them, "+", a long press and the upload button close the editor first, and ask
  instead when there are changes in it (`MainViewModel.closeEditorOrAsk`).

Three things about Material's sheet that the code works around, and that a port has to check
in its own toolkit:

- `confirmValueChange` – the hook that may refuse a stop – is called not only when the sheet
  is let go. The scaffold also calls it while it describes the handle to screen readers, to
  find out which actions to offer. A hook that opens the editor or ends the selection would do
  so whenever that description is built. So the hook only answers (`allowed` of
  `PoiSheet.arriving`), and what follows from a move is done where the release of the finger
  is seen (`follow` in `MainScreen`).
- The hook is also asked by the sheet's own `expand()`, `partialExpand()` and `hide()`. That is
  why `arriving` allows the stop the app wants in any case.
- A sheet that is out of sight is placed below the scaffold, not removed. Its rounded top
  showed in the strip of the system's navigation bar, so the screen is cut off at its edges
  (`clipToBounds`).

**The preview** says which POI it is, offers "Still here" and a QR scan, and leads to the editor:

| | |
|---|---|
| First line | The name (20 sp, semi-bold, line height 25 sp, up to two lines, then cut with "…"; struck through if the POI is closed). It is the line one reads while walking, hence larger than the rest (16 sp). A POI without a name shows its type here instead. The type ("Restaurant", 16 sp, right-aligned, at most 150 dp wide and two lines) stands at the right end of this line, on the baseline of the name; it is left out when the name already is the type. After it, a small pencil if the POI has changes that are not uploaded yet. Type and pencil are red if its last upload failed. No distance is shown. **A long press on the name copies it** to the clipboard. Android confirms the copy itself (Android 13 and later; the app needs 15), so the app shows no message. A POI without a name copies nothing: its line shows the type. Screen readers announce the long press as "Copy name" |
| Second line | The opening hours with `:00` removed to save space ("Mo-Sa 10-19:30"), or "no opening hours" in red, or "closed" for a closed POI |
| Only for a [long untouched POI](#long-untouched-pois) | "Not edited for 7 years" on pale yellow (`#FFF3C4`, text `#4A3B00`, corners 6 dp): in words what the yellow ring of its marker said, which the pin does not show |
| Only with an [open conflict](#when-somebody-else-changes-the-same-poi) | "Someone else changed this too. Tap to choose." in red; a tap opens [the question](#the-question). Opening the editor asks it first, too, and then opens the editor |
| **"Still here"** | Sets the [check date](#check-dates) to today. The button then says "Checked" with a green mark, and another tap takes the check back. For a closed POI it says "Still closed": what is confirmed is the state on the map. Green and disabled when there is nothing to add: the POI was checked lately, or the user added it. The preview stays after it, so that the result can be seen and taken back; the disc in the pin turns green |
| **"QR"** | With the scanner icon (a QR code inside a viewfinder; "Scan QR code" for screen readers): scans a code for this POI without opening the editor, and stores the link at once. See [From the preview](#from-the-preview) |
| **"AI"** | Only when turned on in the [menu](#menu-dialog): the AI sign and menu scanner. Last, as in the bottom bar of the editor |
| A tap anywhere else on the preview | Opens the [editor](#poi-editor), as pulling the sheet up and a tap on the handle do. Screen readers announce it as "Edit details". There is no button for it. Until 2026-12-27 an **"Edit"** button with a pencil stood where "QR" is now; the user found it confusing on so small a panel |

- The buttons are at least 48 dp high, 8 dp apart; "Still here" takes the width the others
  leave. They stand below the text. From 600 dp of width inside the preview on they stand to
  the right of the text, 340 dp wide together (`WideMenu`, `WideMenuButtons`), because height
  is short on a phone held sideways.
- The preview has no card and no border of its own: the sheet is its ground (`surface`, a
  shadow of 8 dp, Material's rounded top corners).
- Its buttons and the tap are **disabled while an upload runs**, and the editor does not open
  then: a change made in that moment could be lost. A download does not disable them, whatever
  it brings is put under the change
  ([When somebody else changes the same POI](#when-somebody-else-changes-the-same-poi)).

**Buttons** on the map, top right, from the top: menu, upload or update (see below), switch between street map and aerial imagery, and, in the
primary colour, **"+"**, which starts adding a POI. A long press on the map does the same at the
pressed spot. Top left, smaller: the
switch that pauses the recording, unless nothing is to be recorded ([The button on the map](#the-button-on-the-map)). Bottom right, alone
and riding on the sheet: **my location**. (Until 2026-12-26 the two had each other's place:
"my location" was the last of the column and "+" stood at the bottom right.) See
[Adding and moving a POI](#adding-and-moving-a-poi), also for what the screen looks like while
a position is being chosen.

The second button from the top has two faces, depending on whether there is anything to send:

| Pending changes | Icon | A tap |
|---|---|---|
| One or more | Cloud with an arrow up (`ic_cloud_upload`), with a badge counting the POIs that have pending changes | Opens the [upload dialog](#upload-dialog) |
| None | Circular arrow (Material's "Refresh"), no badge | Updates the area: the stored POIs of the box around the list centre are thrown away and replaced by fresh ones, at once and without a question. See [Download](#download) |

It changes by itself when the first change is made, and back when the last one has been uploaded
or discarded. Without a list centre (no position fix and no remembered place) the update only
says "Move the map to the area to update first".

**The status line** shows the first of these that applies, and nothing when none does:

| When | Text | Colour |
|---|---|---|
| A download or an upload is running | "Downloading…" / "Uploading…", with a small spinner | Neutral |
| No position fix and no remembered place | "Waiting for your location… Or drag the map to the place you want to survey." | Neutral |
| The surroundings are not downloaded | "No data for this area. Tap to download." | Red |
| Changes have been waiting for their upload ([Suggesting the upload](#suggesting-the-upload)) | "51 changes are waiting on this phone. Tap to upload them to OpenStreetMap." / "1 change is waiting on this phone. Tap to upload it to OpenStreetMap." | Yellow |
| They were downloaded, but not lately | "This area was downloaded more than 3 days ago. Tap to refresh." | Yellow |
| They are downloaded and no POI is on the part of the map that was read | "No POIs on this part of the map." | Neutral |
| More POIs are in view than have a marker (above) | "Zoom in to see all the POIs." | Neutral |

The red line and the one about old data are seldom seen, because the app fetches missing data,
and renews old data, by itself. They are left for the cases in which it does not: the map is zoomed far out, the last download failed here, or the
user has just removed the data. The exact conditions are in [Download](#download). In the
placing mode only the red line and the yellow one about old data are shown; the panel says the
rest.

Messages about finished or failed operations appear as a snackbar ("Test Bakery will be added
with your next upload"). The one that follows a
removal ("Crêperie Elo will be removed with your next upload") stays longer and has an **Undo**
action (see [Removing a POI](#removing-a-poi)). Messages about what somebody else did to a POI
the user has changed stay longer too, the one about a conflict with the action **Choose**. A
newer message replaces one still showing.

### POI editor

The upper stop of the sheet on the [main screen](#main-screen): opened from the preview of the
selected POI – by pulling the sheet up, by a tap on its handle or anywhere on the preview that is
not a button – and for a POI that is being added. It lies on the sheet's ground (`surface`), under the
handle. Top bar: an arrow that points down ("Close the details"), which closes the editor and
leaves the preview, and the
POI's type ("Fast food"). The QR scan and the AI scanner are buttons of the bar at the bottom,
described after this list. Then:

- Only for a [long untouched POI](#long-untouched-pois): a pale yellow box (`#FFF3C4`, text
  `#4A3B00` – the colours of the "downloaded more than 3 days ago" line) with "Not edited for 7
  years" and, smaller, "Nobody has confirmed it since. Check the name and the details with
  extra care." It says in words what the yellow ring of the marker meant.
- **Kind of place** – the type ("Restaurant", for a closed place "Restaurant (closed)") with its
  main tag under it in small monospace, and a button "Change…", see
  [Changing the kind of place](#changing-the-kind-of-place). When the tag is not the downloaded
  one, both are shown: `amenity=restaurant → shop=supermarket`.
- **Name** – a text field. Typing shows brand suggestions underneath
  (see [Name suggestions](#name-suggestions)). "Done" on the keyboard leaves the field, which
  closes that list. The keyboard starts the name with a capital and leaves the following words
  as typed (sentence capitalisation, not one capital per word).
- Only when the POI goes by the name of a brand its tags do not name: a box "Looks like …"
  that offers the brand's tags, see [A brand the tags do not name](#a-brand-the-tags-do-not-name).
- Only when the name has become a completely different one: a box "New name, new business?" that
  offers to remove what is left of the previous business, see
  [A completely different name](#a-completely-different-name). "Save" asks the same if the box
  has not been answered. The same box, in other words, comes after a change of the kind of place.
- **Cuisine** – only for places that serve food: a row of chips, see [Cuisine](#cuisine).
- **Opening hours** – see [Opening hours](#opening-hours).
- **Website and social media** – the links the POI has, and the buttons "Scan QR code" and
  "Paste link"; see [Links and QR codes](#links-and-qr-codes).
- **Position** – a "Move…" button with a pin icon, see [Moving](#moving). After a move: "Moved
  5.1 m from where it is on the map now.", the button reads "Move again…" and a "Put back"
  button stands beside it. For an object that cannot be moved, only the sentence "It is drawn as
  an area or belongs to another object, so it cannot be moved here."
- **Status** – "Last checked on 2024-10-30 (775 days ago)." or "Never checked on the ground.",
  the note "Saving marks it as checked today.", and two buttons side by side: "It has closed
  down" (for a closed POI "It is open again", see [Closed POIs](#closed-pois)), and in red, with
  a bin icon, "Delete permanently…" (see [Removing a POI](#removing-a-poi)).
- **All tags** – every tag as a key/value row with a cross at its end ("Remove tag …" for
  screen readers) that removes the tag at once, without asking: like every change here it is
  stored only with the button at the bottom. Tapping the row opens a dialog to change key or
  value or delete the tag; "Add tag" adds one. This is the escape hatch for everything the form
  above has no control for. A removed `check_date` comes back with today's date on saving.
- A link "node 123, version 6 on openstreetmap.org" that opens the object's page in the browser.
  Next to it, a share icon opens the system share sheet with that URL as plain text (and the
  POI's name as subject when it has one). Left at the very bottom on purpose: it is a
  nice-to-have, not part of the survey. Like the link, it is absent for a new POI.
- If the last upload of this POI failed, the reason in red.

One button is fixed at the bottom. Its label says what it will do: **"Still there ✓"** when
nothing was changed (**"Still closed ✓"** for a closed POI), **"Save"** otherwise – a new
position counts as a change. Either way it
stores the tags and the position as a pending edit and stamps the check date.

To its right in the same bar (12 dp of margin, 8 dp between the buttons, the first one taking
the width the others leave) stand the two cameras, outlined, each an 18 dp icon and two letters:
**"QR"** ("Scan QR code" for screen readers; see [Links and QR codes](#links-and-qr-codes)) and,
when it is turned on, **"AI"** ("Read a sign with AI"; see
[AI icon in the editor](#ai-icon-in-the-editor)). The bar stays above the keyboard, so both are
under the thumb while the name is typed. The preview has the same two in the same order beside
"Still here". (Up to version 0.3 they were icons in the top bar.)

Leaving with unsaved changes – the arrow, system back, pushing the sheet down by its handle, a
tap on its handle, or on a wide screen a tap on the map beside it – asks "Discard changes?" –
"Keep editing" / "Discard". Leaving without changes just closes. Either way the POI stays
selected and its preview is there again, except for a new POI that was not added.

**For a POI the user added** the same editor leaves out what makes no sense for it; the list is
in [Adding](#adding).

Values typed by the user are trimmed, empty ones are dropped, and keys and values are cut to
255 characters, the API's limit (`TagDiff.clean`).

#### AI icon in the editor

In the bottom bar, after the "QR" button, for every POI (stored or being added) when "Show the AI button
on a POI" is on. The button (sparkle and "AI"; "Read a sign with AI" for screen readers) runs the same AI sign
& menu scanner as the AI button of the preview – setup dialog on first use, camera, "Extracting
details", review – but for the form of the editor. The review differs in two points: its button is
**"Fill in"** instead of "Save to POI", and it has no "Open in editor" (the editor is open already).
"Fill in" writes the values that are ticked into the form (`EditorSession.applyExtracted`, which
uses `PoiTagApplier` like the scan from the preview: the name, the website or social link, `phone` –
`contact:phone` if only that one is there – and `opening_hours`) on top of any edits already made
there, and stores nothing: the user still checks the form and taps the bottom button. "Cancel", or
an error, leaves the form as it was. In the code, a scan whose `AiScanUiState.poiKey` is `null` is
one for the editor (`MainViewModel.startAiScanInEditor`).

In both places a name that the sign prints in capitals reaches the review in ordinary
capitalisation: see [A name read in capitals](#a-name-read-in-capitals).

**The keyboard in the review**, in both places: a tap on one of the four checkboxes takes the
keyboard away, whether it ticks or unticks – the field that was being typed in loses the focus
(`ExtractedFieldRow` in `ui/AiScanUi.kt`), so the dialog has the whole screen again and its
buttons are in view. A tap on a field, the one just left or another, brings the keyboard back.

### Upload dialog

Shows, in this order: the login state (the login offer described in [Logging in](#logging-in),
or "Logged in as …", or setup instructions when the build has no client id); the changeset comment, pre-filled
(see [Upload](#upload)) and editable; and every pending edit with its tag changes written as
`key: old → new`, `+ key = value` (added) or `− key = value` (removed), each with an undo button
that throws that POI's changes away. A pending removal shows no tag lines but, in red, "Delete"
or – for an object that keeps its shape – "Mark as gone; its shape stays on the map". A POI the
user added has "New" under its title, in the primary colour, and all its tags as `+` lines; its
undo button discards the POI. A moved POI has "Moved 5.1 m" there, before its tag lines. "Upload"
is enabled once the user is logged in, there is at
least one edit without an open conflict and the comment is not empty. An edit with an open
conflict has, in red, "Someone else changed this too. It is not uploaded until you choose which
version to keep." and a button "Choose…" that opens [the question](#the-question) on top of the
dialog. The proposed comment does not count such edits.

### Suggesting the upload

Pending edits exist on this phone only, and the longer they wait, the likelier somebody else
edits the same POIs. So the status line suggests uploading them (`UploadReminder.due`) when
one of these is true:

- **more than 50** POIs have pending edits (`MAX_PENDING`; 51 is the first number that counts);
- the pending edit that has waited longest is **older than 2 hours** (`MAX_AGE_MS`). Its age is
  counted from when it was last changed (`edit.updated`), so editing the POI again starts it
  anew.

A tap on the line opens the [upload dialog](#upload-dialog). It is only a suggestion: nothing is
sent without "Upload" there, and it cannot be dismissed, but it covers nothing that is needed
and goes when the edits are uploaded or discarded. It comes before the line about old data,
which would otherwise hide it, and after the red one. It is not shown in the placing mode. Without an account it shows all the same: the dialog it opens offers the
login. An edit the server refused, or one with an open conflict, still
counts: the dialog says what is wrong with it.

Edits grow old while nothing happens that redraws the screen, so the clock is read again every
minute while the app is on screen and each time it comes back (`rememberNow` in
`ui/MainScreen.kt`).

### Menu dialog

Account (the user's name and "Log out"; without an account the login offer of
[Logging in](#logging-in); the setup instructions in a build without a client id), "How long
a POI stays green" (three chips, "60 days", "6 months" and "12 months", of which one is
selected; a tap takes effect at once on everything that shows whether a POI is checked, see
[Check dates](#check-dates); the note above them says that schools, hospitals, churches and the
like always stay green for 12 months), "Remove downloaded data" (pending changes are kept),
"Cell towers and Wi-Fi…" (under a line that says whether anything is recorded; it opens the dialog described under [Settings](#settings)), "AI sign & menu
scanner" (the chosen method, a switch "Show the AI button on a POI", and "AI settings…"), the version (in the APK from GitHub with a line above it while a newer
release is known, see [Update check](#update-check)), and
the credits required by the data and software licences (OpenStreetMap, OpenFreeMap and
OpenMapTiles with the OSM Bright style, Esri, the name-suggestion-index, country-coder, MapLibre
Native, ZXing).

The AI button of the POI menu (next to "Still here") is shown by default. The switch turns it
off; the choice is stored with the other AI settings (`AiPrefs.showButton`, key `show_button` in
the `ai` SharedPreferences file, default `true`) and takes effect at once. Every change to the AI
settings writes the switch's value, so an install where the user saved an AI method while the
default was still `false` keeps the button hidden until the switch is turned on. The same switch shows
the [AI icon in the editor](#ai-icon-in-the-editor).

### AI settings dialog

The AI button is there from the start, and nothing about it is asked until it is used: the
first tap on it (on a POI, or the icon in the editor) opens this dialog as **"Choose AI scanner
method"** – "Pick how to extract name, website, phone, and opening hours from a sign or menu
photo. You can change this anytime in Settings." – with the button "Continue", which goes on
to the camera. Later it is reached from the menu ("AI settings…") as "AI sign & menu scanner",
with "Save". `AiPrefs.isConfigured` says whether it still has to come first: a method is
chosen, and for Claude a key is stored.

Three methods, one of which is selected (`AiMethod`; the first to begin with):

| Method | Text under it |
|---|---|
| "1. On-device AI (Gemini Nano)" | "Analyzes the photo directly on your Pixel using Gemini Nano. Works offline." |
| "2. OCR + AI parsing" | "Reads small text with ML Kit OCR first, then structures it on-device." |
| "3. Claude (Anthropic API)" | "Sends the photo to (the model). Highest accuracy on complex signs and menus; requires internet and an API key of your own." |

**With Claude selected**, four more things show, in this order:

1. The note "The key comes from the Claude Console, an account of its own that is billed per
   photo. A subscription in the Claude app does not cover it." It is there because the two are
   easily taken for one: somebody who pays for the Claude app expects to be done.
2. **"Get a key"** opens the page of the Claude Console where keys are made
   (`ClaudeClient.KEYS_PAGE`, `https://platform.claude.com/keys/api-keys`) in a tab of the
   browser that lies over the app (a Custom Tab; an ordinary browser window if the browser has
   no such tabs, and nothing at all on a phone without a browser). Someone who is not signed in gets the Console's sign-in first. Back leads to the
   dialog, which is as it was left.
3. **"Paste"** puts what was copied into the field, without the keyboard and without a long
   press. Nothing happens when nothing is copied.
4. The field **"Anthropic API key"** (one line, shown as dots, "Show" / "Hide" at its end;
   below it "Uses (the model). Stored only on this device.").

**The key is checked before it is stored.** "Continue" / "Save" reads "Checking the key…" and
cannot be tapped while `ClaudeClient.checkKey` asks Anthropic for one entry of the list of
models (`GET /v1/models?limit=1` with the headers `x-api-key` and `anthropic-version`). That
request needs a valid key and costs nothing. Its answer is one of three (`KeyCheck`):

| Answer | Meaning | What the dialog does |
|---|---|---|
| 2xx | `ACCEPTED` | Stores method and key, closes |
| 401 or 403 | `REFUSED` | Stays open and stores nothing; the field turns red with "Claude does not accept this key. Check that all of it was copied." until the field holds something else |
| Anything else, or no connection | `UNKNOWN` | Stores and closes: the key is taken as it is, and the first photo will tell |

Text that cannot be a key – it is empty, or holds a space, a line break or a letter outside
ASCII, as when a sentence was pasted by mistake – is `REFUSED` without being sent anywhere: it
could not travel in a header. A check that is still running when the dialog is closed stores
nothing.

"Accepted" says that the key exists, not that its account has credit; a key without credit is
found out by the first photo, whose error is shown as Anthropic words it.

**Why there is no "Sign in with Claude".** It was asked for and looked into on 2026-12-26.
The Claude app has no way of handing a key, or its login, to another app, and Anthropic does
not allow other developers to offer the Claude.ai login or to send requests on a Claude
subscription. What Anthropic does offer for this is *linked billing* (a beta): the user
approves the app on a page of Anthropic's and is billed through their own Claude Console
organization, with no key to copy. It needs things this app does not have: a server of the
developer's that holds the app's credentials and takes the redirect on an `https` address of a
domain proved to Anthropic, and a developer organization that has accepted the beta's terms.
The approving user also needs a Console organization with credit, which a subscriber of the
Claude app does not have by that alone. See [Not done](#not-done) and
[Porting to iOS](#porting-to-ios).

## App icon

The launcher icon is a shop front that is still there: a striped awning over a white front,
with a check mark where the door would be. The shop stands for what the app looks after, the
check mark for its main gesture. A map pin was left out on purpose: it says "map", not "shop",
and plenty of map apps already use one.

The name under the icon is **Still There** (`app_name` in `res/values/strings.xml`, the label
of the application and of its one activity). Keep it that short: a launcher shows one line of
about 12 characters, and the earlier "Still There – POI survey" was cut to "Still There – …".
The long form stays where there is room for it, in the title of `PRIVACY.md` and as the Gradle
project name (`rootProject.name`). The name sent to servers is a third thing, `StillThere`
without a space (`AppInfo.NAME`), and does not change with the label.

| Part | Colour |
|---|---|
| Background | A gradient from `#00897B` at the top left to `#00594F` at the bottom right |
| The front of the shop; stripes 1, 3 and 5 of the awning | White |
| Stripes 2 and 4 | `#B2FF59`, the ring of a checked marker on the map (see [Map](#map)) |
| Check mark | `#00695C` |
| The shade of the awning on the front | `#003D36` at 30 % opacity |

The drawing uses the 108 × 108 canvas of an Android adaptive icon, of which a launcher shows
the middle 72 × 72 under a mask of its own (circle, rounded square). Everything but the
background lies inside the circle of radius 33 around the centre (54, 54), which every mask
keeps:

- **Awning** – its top edge is at y = 30, from x = 34 to 74, the two corners rounded by 2.5;
  it widens to x = 28 … 80 at y = 45. Five stripes of equal width (8 at the top, 10.4 at the
  bottom), each ending in a half circle of radius 5.2 that hangs below y = 45.
- **Front** – from x = 32 to 76, from under the awning down to y = 78, the bottom corners
  rounded by 3.5.
- **Shade** – a band 1.8 wide on the front, following the half circles.
- **Check mark** – the line (43.5, 64.5) → (50.5, 71.5) → (65, 57), 5.5 wide, with round ends
  and a round corner.

The whole icon as SVG, with the same paths as the Android files:

```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="#00897B"/><stop offset="1" stop-color="#00594F"/>
  </linearGradient>
  <rect width="108" height="108" fill="url(#bg)"/>
  <path fill="#FFFFFF" d="M32,44H76V74.5A3.5,3.5 0 0 1 72.5,78H35.5A3.5,3.5 0 0 1 32,74.5Z"/>
  <path fill="#003D36" fill-opacity="0.3" d="M32,45V51.9A7,7 0 0 0 38.4,49.69A7,7 0 0 0 48.8,49.69A7,7 0 0 0 59.2,49.69A7,7 0 0 0 69.6,49.69A7,7 0 0 0 76,51.9V45Z"/>
  <path fill="#00695C" d="M45.44,62.56L50.5,67.61L63.06,55.06A2.75,2.75 0 0 1 66.94,58.94L52.44,73.44A2.75,2.75 0 0 1 48.56,73.44L41.56,66.44A2.75,2.75 0 0 1 45.44,62.56Z"/>
  <path fill="#FFFFFF" d="M33.07,32.32Q34,30 36.5,30L42,30L38.4,45A5.2,5.2 0 0 1 28,45Z"/>
  <path fill="#B2FF59" d="M42,30L50,30L48.8,45A5.2,5.2 0 0 1 38.4,45Z"/>
  <path fill="#FFFFFF" d="M50,30L58,30L59.2,45A5.2,5.2 0 0 1 48.8,45Z"/>
  <path fill="#B2FF59" d="M58,30L66,30L69.6,45A5.2,5.2 0 0 1 59.2,45Z"/>
  <path fill="#FFFFFF" d="M66,30L71.5,30Q74,30 74.93,32.32L80,45A5.2,5.2 0 0 1 69.6,45Z"/>
</svg>
```

On Android the icon is three vector drawables in `app/src/main/res/drawable/`, put together by
`mipmap-anydpi/ic_launcher.xml` (and `ic_launcher_round.xml`, with the same content):

| File | Layer |
|---|---|
| `ic_launcher_background.xml` | The gradient |
| `ic_launcher_foreground.xml` | The shop front in colour |
| `ic_launcher_monochrome.xml` | The shop front in one colour, for the launcher's "themed icons". The check mark is cut out of the front, the front starts 1.8 below the half circles (a gap where the colour version has the shade), and stripes 2 and 4 have 55 % opacity |

There are no bitmap icons: with a minimum SDK of 35 every device draws the adaptive icon, so
the WebP files of the project template were removed. A 512 px picture for a store listing has
not been made.

## What counts as a POI

The rules are in `core/osm/PoiKind.kt`.

**Main key.** An object's *main key* is the first key of this list that it carries with a value
other than `no`:

```
amenity, shop, craft, tourism, historic, club, office, healthcare, leisure, emergency,
attraction, xmas:feature,
highway, railway, natural, waterway, man_made, power, aeroway, aerialway, marker,
public_transport, traffic_sign, hazard, telecom, advertising, playground, traffic_calming,
cemetery, military, barrier, building, entrance, building:part, indoor, boundary, landuse
```

A key with a *lifecycle prefix* counts too: `disused:shop` is the key `shop`. The prefixes are
`proposed, planned, construction, disused, abandoned, ruins, demolished, removed, razed,
destroyed, was, closed, historic`. A plain key beats a prefixed one, with one exception: a
prefixed key from the first row beats a plain key from the later rows, so a closed shop inside a
`building=yes` is still a shop.

**POI or not.** Only the main key's value decides:

| Main key | POI when |
|---|---|
| `shop`, `craft`, `office`, `healthcare`, `club` | always |
| `amenity` | the value is not in the exclusion list (benches, parking, post boxes, vending machines, reception desks, … – `AMENITY_EXCEPT`; `drinking_water` is deliberately *not* excluded, so drinking fountains are listed and can be added); `recycling` only with `recycling_type=centre` |
| `tourism` | not `attraction, viewpoint, artwork, picnic_site, camp_pitch, wilderness_hut, cabin`; `information` only with `information=office` or `visitor_centre` |
| `leisure` | the value is in `LEISURE_ONLY` (sports centres, fitness centres, saunas, …) |
| `emergency` | `ambulance_station, mountain_rescue, ses_station, water_rescue, air_rescue_service` |
| `military` | `office, school, academy` |
| `attraction` | `big_wheel, amusement_ride, winery, maze, carousel, geosite, train, summer_toboggan, river_rafting` |
| `xmas:feature` | not `tree` |
| anything else | never |

An object whose main key has the prefix `was`, `demolished`, `removed`, `razed` or `destroyed`
is gone for good and is not listed.

The complete value lists are constants at the top of `PoiKind.kt`; copy them as they are.

### Closed POIs

"It has closed down" moves the main key and every other key of the first row above into the
`disused:` namespace (`shop=bakery` → `disused:shop=bakery`). Everything else – name, address,
opening hours – stays, ready for whoever maps the next tenant. "It is open again" moves them
back and removes a `disused=yes` tag if there is one. A POI counts as closed when its main key
starts with `disused:`.

If the next tenant is there already, "It is open again" is the wrong button: it brings back the old
kind of place. The text under the buttons of a closed POI therefore ends "If somebody else is in
there now, use “Change…” at the top." ([Changing the kind of place](#changing-the-kind-of-place)).

### Labels

There is no preset database. The type shown for a POI is its main value made readable:
underscores become spaces and the first letter is capitalised (`fast_food` → "Fast food").
For `shop`, `office` and `club` the key is appended ("Clothes shop", "Insurance office"). A
value of `yes` or an empty one falls back to the key ("Shop"). Only the first of several
`;`-separated values is used. `atm` is written "ATM". Labels are English only.

Where that rule reads wrong, the tag has a wording of its own (`LABELS` in `PoiLabel.kt`, looked
up by `key=value` after the first value was taken). They were written when the list of types for
new POIs made the awkward ones visible, and apply everywhere a type is shown:

| Key | Value → label |
|---|---|
| `amenity` | biergarten → Beer garden · doctors → Doctor · fuel → Fuel station · gambling → Gambling venue · ice_cream → Ice cream parlour · internet_cafe → Internet café · recycling → Recycling centre · townhall → Town hall · training → Training centre · veterinary → Vet |
| `shop` | agrarian → Farm supplies shop · bakery → Bakery · beauty → Beauty salon · bookmaker → Bookmaker · books → Bookshop · boutique → Boutique · butcher → Butcher · car → Car dealer · chemist → Drugstore (chemist) · coffee → Coffee retailer · convenience → Convenience store · copyshop → Copy shop · country_store → Country store · deli → Delicatessen · department_store → Department store · doityourself → DIY shop · doors → Door shop · dry_cleaning → Dry cleaner · florist → Florist · funeral_directors → Funeral directors · garden_centre → Garden centre · gas → Bottled gas shop · general → General store · greengrocer → Greengrocer · hairdresser → Hairdresser · hearing_aids → Hearing aid shop · herbalist → Herbalist · hifi → Hi-fi shop · jewelry → Jewellery shop · kiosk → Kiosk · laundry → Laundry · locksmith → Locksmith · mall → Shopping centre · massage → Massage parlour · money_lender → Money lender · motorcycle → Motorcycle dealer · newsagent → Newsagent · optician → Optician · pawnbroker → Pawnbroker · perfumery → Perfumery · pet_grooming → Pet grooming · religion → Religious goods shop · seafood → Fishmonger · shoe_repair → Shoe repair · shoes → Shoe shop · storage_rental → Self storage · supermarket → Supermarket · tattoo → Tattoo parlour · tea → Tea retailer · tiles → Tile shop · tobacco → Tobacconist · toys → Toy shop · trade → Trade supplies · travel_agency → Travel agency · tyres → Tyre shop · variety_store → Variety store · watches → Watch shop · wholesale → Wholesaler |
| `office` | accountant → Accountant · advertising_agency → Advertising agency · architect → Architect · construction_company → Construction company · coworking → Coworking space · diplomatic → Embassy or consulate · employment_agency → Employment agency · engineer → Engineering office · estate_agent → Estate agent · financial_advisor → Financial advisor · it → IT office · lawyer → Lawyer · moving_company → Moving company · ngo → NGO office · notary → Notary · religion → Religious office · tax_advisor → Tax advisor · union → Trade union office |
| `healthcare` | alternative → Alternative medicine · laboratory → Medical laboratory |
| `craft` | cleaning → Cleaning service · glaziery → Glazier · hvac → Heating and air conditioning |
| `club` | sport → Sports club |
| `tourism` | apartment → Holiday apartment · gallery → Art gallery · information → Tourist information |
| `leisure` | dance → Dance venue |

The key matters: `craft=bakery` is "Bakery" by the general rule, `shop=fuel` stays "Fuel shop".

Two labels look at more than the main tag (`PoiLabel.type`, not `typeOf`): those of social
facilities and of nail salons. `amenity=social_facility` covers everything from a food bank to a nursing home, so the homes and the places for elderly
people are named after `social_facility` (first value) and `social_facility:for`, which counts as
"for seniors" when `senior` is one of its `;`-separated values:

| `social_facility` | For seniors | Otherwise |
|---|---|---|
| `nursing_home` | Nursing home | Nursing home |
| `assisted_living` | Assisted living | Assisted living |
| `group_home` | Retirement home | Social facility |
| anything else, or missing | Senior facility | Social facility |

`shop=beauty` is any beauty salon, and `beauty` lists what is done there. Where that is nails and
nothing else – `beauty`, split at `;` and trimmed, has the one value `nails` – the label is "Nail
salon". With `beauty=nails;waxing`, any other value or no `beauty` at all it stays "Beauty salon".
As everywhere, the first value of `shop` is the one that counts, and a closed salon
(`disused:shop=beauty`) is named the same way.

The name shown is the first non-empty of `name`, `name:en`, `int_name`, `brand`, `operator`.

## Removing a POI

This is for a POI of which nothing is left: the shop became a flat, or the object was a mistake.
A business that closed while its premises are still there is marked with "It has closed down"
instead ([Closed POIs](#closed-pois)); the confirmation dialog says so.

### What happens to the object

Whether an object can really be deleted follows one rule: only a node that no way and no relation refers to
(`OsmElement.canBeDeleted`).

| Object | With the next upload |
|---|---|
| A node that nothing refers to | It is deleted (`DELETE`, see [Upload](#upload)) |
| A way, a relation, or a node that is part of one | It stays, because its shape may be a building or part of something else, and is *marked as gone* |

Marking as gone (`PoiKind.markGone`): the main key and every other key of the first row of the
[main-key list](#what-counts-as-a-poi), with or without `disused:`, move into the `was:`
namespace – `shop=bakery` and `disused:shop=bakery` both become `was:shop=bakery` – and a
`disused=yes` tag is dropped. `check_date` is set to the day of the removal. By the POI rules
above, such an object is no longer listed, in this app.

Whether something refers to a node is known from the download: the parser remembers every
`<nd ref>` and `<member>` it reads and flags the returned objects that are referred to
(`isMember`). An answer to `/map` contains every way and relation that uses one of its nodes,
so the flag is complete there. An object fetched on its own says nothing about it, so the flag
the app already had is kept.

### In the app

1. In the editor, "Delete permanently…" (open and closed POIs alike).
2. A confirmation dialog "Delete Crêperie Elo?" with Cancel / Delete. Its first paragraph depends on
   the object. For a node that can be deleted: "It will be deleted from OpenStreetMap with your
   next upload. Until then you can undo this." Otherwise: "It is drawn as an area or belongs to
   another object, so its shape stays on the map. With your next upload it is marked as gone and
   stops being a POI." The second paragraph is always: "Do this only when nothing is left of it.
   If the business has closed and the premises are still there, use “It has closed down”
   instead: name and address then stay for whoever maps the next tenant."
3. Confirming closes the editor – unsaved changes in it are dropped – and stores a pending
   removal. The POI disappears from the list and from the map at once, and the upload badge
   counts it.
4. Until the upload, the removal can be taken back in two places. **Undo** in the snackbar puts
   the POI back exactly as it was, including changes and a move that were pending before the
   removal (`ReplacedEdit`). The
   undo button in the upload dialog throws away everything pending for that POI, as it does for
   every row there.

A POI the user added and has not uploaded is not removed this way: there is nothing to remove
from the map. Its editor offers "Discard this POI…" instead, see [Adding](#adding).

### Never removing what the user has not seen

A removal is a decision about the version of the object the user was looking at. If the object
changed on the server in the meantime – somebody may have fixed it, or mapped the next tenant –
the removal is dropped and the POI comes back into the list for another look:

- **right after the decision:** the app compares the object with the server in the background,
  as after every change; the message "… was changed by someone else, so it will not be removed.
  Have another look at it" then takes the place of the one that announced the removal;
- **when downloading:** if a download brings a different version of an object that has a pending
  removal, the removal is deleted;
- **when uploading:** see the table in [Upload](#upload).

How a pending removal is stored is in [Pending edits](#pending-edits).

## Adding and moving a POI

Both are for what a survey finds wrong with the map itself: a shop that is not on it, or one
that is drawn at the wrong door. Both begin by choosing a position, in the same way.

### Choosing a position

The main screen turns into a *placing mode* (`Placement` in `ui/MainViewModel.kt`): a red pin
stands still in the middle of the map and the user drags the map under it. That is more exact
than dragging a marker, because the finger never covers the spot.

- **The pin** is a 48 dp drawable (`ic_place_pin.xml`) whose tip is the middle of its bottom
  edge. It is drawn over the map view, not by the map, and shifted up by half its height, so
  that the tip is exactly at the centre of the map. A 7 dp dark dot with a white rim marks the
  same point and stays readable over aerial imagery.
- **The position** is the centre of the map at the moment of confirming, rounded to 7 decimals
  (`Geo.rounded`), which is what OSM stores.
- **On entry** tracking is turned off and the map goes to the starting position with a 400 ms
  animation, zooming in to **zoom 18** if it is further out (it never zooms out).
- **A panel** below the map, which gets that much shorter: a title, one line of instruction, at
  most one remark, and two buttons (table below). Its height is fixed – 124 sp for the text plus
  108 dp for buttons and margins, 232 dp at the normal font size, but at most 45 % of the screen
  (`PlacingTextHeight`, `PlacingFrameHeight`, `MAX_PLACING_SHARE`) – because the pin would move
  if the map changed its size whenever a remark comes or goes. It scrolls should the text not
  fit. A spinner takes its place while a download runs.
- **The sheet** is out of sight, and no POI has the red pin: the pin of the placing mode is
  the only one. A selection is kept for afterwards when a POI is moved, and ended when one is
  added.
- **Buttons on the map:** menu, upload and "+" are hidden; the layer switch stays, alone in
  the upper right corner, and so does "my location" in the lower right one, above the panel.
  "My location" does not turn tracking back on here. It moves the map to the device once – "it is where I am
  standing" – so that the map does not slide away under the pin afterwards.
- **Markers** of the listed POIs stay on the map but do not react to taps, and a long press does
  nothing.
- **The list centre follows the pin** every time the map comes to rest, so the markers and the
  status line are those of the place the pin points at.
- **Confirming is disabled** while the map is still moving, and below **zoom 17**, where the
  panel says in red "Zoom in to place it precisely." (At zoom 18 one dp is about 0.2 m on the
  ground in Paris; at 16 a finger's width would be several metres.)
- "Cancel" or the system back button leaves the mode and changes nothing.

| | Adding | Moving |
|---|---|---|
| Title | "Add a POI" | "Move Crêperie Elo" |
| Instruction | "Drag the map until the pin points at the place. POIs that are mapped already keep their numbers on the map." | "Drag the map until the pin points at where it really is." |
| Remark | When the area is not downloaded, in red: "Download this area first, to see what is mapped here already." | "3.1 m from where it is on the map now.", updated as the map moves; beyond 100 m also, in red: "That is far. If the business moved to other premises, mark it as closed here and add it there." |
| Buttons | "Cancel", "Next" – or "Download this area" in its place while the area is not downloaded | "Cancel", "Move here" |

Distances are written by `formatDistance`: one decimal below 10 m ("3.1 m"), whole metres below
1 km ("143 m"), then "1.3 km".

How the map reports where it is, and why that needed care, is in [Map](#map).

### Adding

Started with the "+" button (the pin starts at the centre of the map) or with a long press on
the map (the pin starts where the finger was). Not possible while a download or upload runs.

1. **Where:** the placing mode. A POI can only be added where the area is covered by a download
   (see [Download](#download); an old download is good enough): otherwise the user could not
   see what is on the map already and would add it a second time. The status line shows this for
   the list centre; when "Next" is tapped it is checked again for the pin's exact position, and
   a snackbar repeats the remark if it fails.
2. **What:** "Next" opens the type chooser, see [What kind of place](#what-kind-of-place). Its
   back arrow returns to the pin, which is where it was.
3. **Details:** picking a type opens the editor on a new node with that type's tags. Nothing is
   stored yet – the object has the id 0 (`OsmElement.UNSAVED_ID`).
4. **"Add POI"**, the editor's bottom button, stores it as a pending edit with `check_date` set
   to today, and a snackbar says "Test Bakery will be added with your next upload".

**The editor of a POI that is not uploaded yet** differs in these points:

| Part | For a new POI |
|---|---|
| Title | "New: Bakery" |
| Position | "Move…" only; no "Moved … m" line, since it is nowhere on the map yet |
| Status | "New: it is added to OpenStreetMap with your next upload." and, in red with a bin icon, "Discard this POI…". No check date, no "It has closed down", no "Delete permanently…" |
| Link to openstreetmap.org | Left out: the object has no page yet |
| Bottom button | "Add POI" before it is stored for the first time, afterwards always "Save" |
| Leaving before "Add POI" | Always asks: "Discard this new POI?" – "It has not been added yet." – "Keep editing" / "Discard" |

Once stored, the new POI is listed and drawn like any other, with the pencil of an
unsent edit. Its check mark is green and cannot be taken back. It can be opened and edited again,
and moved. It can be thrown away in two places: "Discard this POI…" in its editor – after the
question "Discard Test Bakery?" / "It has not been uploaded, so nothing changes on OpenStreetMap.
This cannot be undone." / "Cancel" / "Discard", followed by the snackbar "Test Bakery discarded"
– and the undo button of its row in the upload dialog.

Only nodes are added. A new POI gets no address and no building: those belong to the house it
is in, which is drawn already or is a job for a desktop editor.

How a new POI is stored and uploaded is in [Storage](#storage), [Pending edits](#pending-edits)
and [Upload](#upload).

### What kind of place

The type chooser (`ui/TypeChooser.kt`) is a full-screen list titled "What is it?" with a search
field ("Bakery, bank, a brand…") on top. Every row shows a label and, under it in small
monospace, the tag it stands for – which is what tells "Tailor" (`craft=tailor`) from "Tailor
shop" (`shop=tailor`). A type that shares its main tag with a more used one shows all its tags, on
up to three lines: "Nursing home" / "amenity=social_facility + social_facility=nursing_home +
social_facility:for=senior". Tapping a row answers the question.

Before anything is typed:

- **"Common"** – 24 hand-picked types, in this order: Restaurant, Cafe, Fast food, Bar, Pub, Ice
  cream parlour, Bakery, Convenience store, Supermarket, Clothes shop, Shoe shop, Hairdresser,
  Beauty salon, Pharmacy, Optician, Bank, ATM, Estate agent, Mobile phone shop, Florist, Gift
  shop, Jewellery shop, Bookshop, Hotel (`COMMON_TAGS` in `core/types/PoiTypes.kt`);
- **"Everything else, most used first"** – the whole list, the common ones included at their
  rank.

While something is typed:

1. the typed text itself, if it is a tag that may be used (see below) and not among the results;
2. up to 30 matching types (`PoiTypes.SEARCH_LIMIT`);
3. under **"Brands"**, up to 8 entries of the name-suggestion-index valid at the pin's position
   (`NsiIndex.suggest` with no tags, so from two characters on and without a preference for a
   type). A row shows the brand, then type and tag: "Carrefour City" / "Convenience store ·
   shop=convenience". The index is loaded when the chooser opens; until it is there, a search
   finds types only;
4. with no result at all: "Nothing found. Try another word, or type the tag itself, for example
   shop=bakery."

What a pick gives the new POI:

| Picked | Tags |
|---|---|
| A type | Its main tag, plus the tags that go with it |
| A brand | The entry's tags as they would be applied to an object without tags (`NsiApply.apply`): type, `name`, `brand`, `brand:wikidata`, … – with the exception for cash machines and vending machines described in [Applying a suggestion](#applying-a-suggestion) |
| A typed tag | That tag alone |

**The list** (`PoiTypes.ALL`, 338 types) is written in the source file one type per line, most
used first: `key=value`, then ` + key=value` for each tag that goes with it, then ` | ` and
synonyms separated by commas. The label is not in the list: it is what [Labels](#labels) gives
for the tag, so the chooser and the rest of the app always agree.

- **Source:** taginfo's value counts of 15 December 2026 for the keys `amenity`, `shop`,
  `craft`, `office`, `tourism`, `leisure`, `healthcare`, `club` and `emergency`. Kept: every
  value used at least 3 000 times that [the POI rules](#what-counts-as-a-poi) accept. A value
  that is no POI by those rules cannot be in the list, since the POI would vanish from the app
  the moment it was added; a unit test checks every entry against the rules.
- **Added by hand:** `tourism=information` and `amenity=recycling`, which the rules accept only
  with a second tag (ranked by the use of that second tag: 32 901 and 38 696),
  `shop=e-cigarette` (14 908), and `amenity=auction_house`, last in the list. That one is rare
  (57 uses), but it is the only tag for auctions the OSM wiki documents; `office=auctioneer`
  (205), `shop=auction_house` (196) and `shop=auction` (151) are used without a wiki page.
  Objects with those tags are shown as POIs like any other shop or office.
- **Places for elderly people** are four types with the same main tag, `amenity=social_facility`,
  told apart by the tags that go with it. `social_facility:for=senior` goes with all four; the
  rank is the use of the added tags together (taginfo, 15 December 2026):

  | Type | `social_facility` | Uses |
  |---|---|---|
  | Senior facility | not set – for when the kind is not known | 73 932 |
  | Nursing home | `nursing_home` – permanent nursing care | 27 125 |
  | Retirement home | `group_home` – a residence with social and medical services | 26 772 |
  | Assisted living | `assisted_living` – like a group home, for more independent residents | 11 533 |

  This is the tagging the OSM wiki recommends; `amenity=nursing_home` and
  `amenity=retirement_home` are deprecated. The value is `senior`, not `seniors` or `elderly`.
  "senior", "seniors" and "elderly" find all four. Because of them a main tag no longer
  identifies a type: `PoiType.id` (all tags in one text) does, and has to be the key of list rows.
  `PoiTypes.find` and a tag typed by hand give the most used type with that main tag, here the
  plain "Social facility".
- **The nail salon** is a type of the same sort: `shop=beauty` with `beauty=nails`, labelled "Nail
  salon" ([Labels](#labels)). OpenStreetMap has no main tag for it; this is the tagging the wiki
  documents and the one iD's "Nail Salon" gives. It is ranked by the use of both tags together
  (35 016 on taginfo, 22 December 2026), which puts it after the motorcycle shop. It is found as
  "nail", "nails", "manicure", "pedicure" and the French "manucure", "onglerie" and "ongles";
  "Beauty salon" lost the synonyms "nail salon", "nails" and "manicure" to it and keeps "spa"
  and "waxing". `shop=beauty` alone – `PoiTypes.find`, a tag typed by hand, the common choices –
  is still the plain "Beauty salon".
- **Left out (21):** values that say the same as a listed one – `healthcare=pharmacy`,
  `=doctor`, `=clinic`, `=hospital`, `=dentist` (the `amenity` types carry them) and
  `healthcare=centre`, `shop=estate_agent` (`office=estate_agent`), `office=travel_agent`
  (`shop=travel_agency`), `shop=fuel` (`amenity=fuel`), `shop=grocery` and `shop=food`
  (convenience store, supermarket), `office=therapist`, `craft=confectionery`,
  `office=administrative` (`office=government`); values that are deprecated or mean nothing
  definite – `shop=outpost`, `amenity=public_building`, `amenity=nursing_home`; and things that
  are no place to visit – `amenity=weighbridge`, `amenity=smoking_area`, `amenity=reception_desk`,
  `amenity=polling_station`.
- **Tags that go with a type**: `healthcare=pharmacy` with
  `amenity=pharmacy`, `healthcare=dentist` with `amenity=dentist`, `healthcare=doctor` with
  `amenity=doctors`, `healthcare=clinic` with `amenity=clinic`, `healthcare=hospital` with
  `amenity=hospital`; the tags of the four types for elderly people above; `beauty=nails` with
  the `shop=beauty` of the nail salon; and the two without
  which the app would not list the object:
  `information=office` with `tourism=information`, `recycling_type=centre` with
  `amenity=recycling`.
- **Synonyms** are words people use for the place that are neither in the label nor in the
  value: "barber" for the hairdresser, "gym" for the fitness centre, "petrol station" and "gas
  station" for fuel, "chemist" for the pharmacy, "coffee" for the cafe, "off licence" and
  "liquor store" for the alcohol shop, "vape" for the e-cigarette shop. 211 of the 338 types
  have some. A few are French ("coiffeur", "boulangerie", "manucure", "onglerie"): the labels are
  English, but the word on the shop front is what comes to mind.

Large places that are usually drawn as areas (school, hospital, stadium…) are in the list like
everything else; the app adds them as a node all the same.

**Search** (`PoiTypes.search`) works like the cuisine search. Query and candidates are
simplified with the same function as brand names (lower case, no accents, no spaces or
punctuation). Each type has search texts: its label, the label from its second word on, from
its third…, the value and its later words, and each synonym with its later words. A type
matches when one of its texts starts with the query. Order: the type whose label *is* the query;
then those whose label starts with it; then all others; within each group most used first. So
"bar" gives Bar before the more used Hairdresser (found through "barber"), "food" gives Food
court before Fast food, and "chemist" gives Pharmacy before Drugstore (chemist). An empty query gives the whole list.

**A tag typed by hand** (`PoiTypes.custom`) is the way to everything the list lacks. The text
must be `key=value` with exactly one `=`; both sides are trimmed and lower-cased, spaces inside
the value become `_`, and both must consist of `a–z`, `0–9`, `_`, `:` and `-`. A tag that is in
the list is answered by the listed type, with the tags that go with it. Any other is accepted
when its key is one of the POI keys (the first row of the [main-key list](#what-counts-as-a-poi))
and an object with just that tag would be a POI: `shop=vacant` and `craft=stand_builder` are
accepted, `amenity=bench` and `highway=bus_stop` are not.

### Changing the kind of place

For the restaurant that became a supermarket, and for the cafe that was mapped as a bar. "Change…"
at the top of the editor opens the type chooser described above, over the editor; back leads to
the editor with nothing changed. It is there for every POI, also one that is being added.

**The object stays.** Its history, position, outline and address belong to the premises. Deleting
it and adding another would lose them, and an outline cannot be deleted at all.

**What is exchanged** – `TypeChange.apply(tags, type)`:

1. The main tag goes, and the new type's tags take its place in the list.
2. So do the keys that only complete the old type: those any listed type with that main tag has
   as [tags that go with it](#what-kind-of-place) (`healthcare` for `amenity=pharmacy`,
   `social_facility` and `social_facility:for` for `amenity=social_facility`, `beauty` for
   `shop=beauty`, …), whatever their value. So a beauty salon that is made a nail salon gets
   `beauty=nails` in place of whatever `beauty` said, and one that is made something else loses
   `beauty` without a question.
3. A closed place is open again: every POI key under `disused:` goes, and `disused=yes`.
4. A second kind of place on the object (`amenity=cafe` + `shop=books`) stays, except when it comes
   before the new one in the [main-key list](#what-counts-as-a-poi) and is a POI by itself: the
   object would go on being shown as that. `historic=*` and `building=*` are never touched.

**A brand** picked in the chooser also says what kind of place it is. The type is exchanged as
above, then the entry is applied as in [Applying a suggestion](#applying-a-suggestion). Two
differences: the old name is not protected by the entry's `p` patterns when it is
[completely different](#a-completely-different-name) from the brand's (they are meant for "Renault
Dupont"), and the question "Use “Five Guys”?" lists only what is overwritten besides the kind of
place and the name. If that is nothing, it is not asked.

**Another answer starts from before the last one** (`EditorSession.tagsBeforeTypePick`). Whoever
taps "Carrefour" by mistake and then "Bakery" gets a bakery with the old name, not one called
Carrefour; what they did in the editor in between is kept. Picking the old kind of place again
restores the POI. For a new POI "the last answer" is the one it was created with.

**What the old business leaves behind** is for the user to decide, in the box and the dialog of
[A completely different name](#a-completely-different-name): all rows ticked, "Keep all" / "Remove
N tags", and the dialog at "Save" if the box has not been answered. The app cannot know whether
another business has moved in or the map was wrong; "Keep all" is the answer for the second.

The box comes when `TypeChange.isAnotherType(when the editor was opened, now)` is true, however the
type was changed: with "Change…", with a brand picked while typing a name, or under "All tags".
These are *not* another type: closing and reopening, a value in place of `yes` or of the deprecated
`shop=organic` under the same key, a value more or less in a `;`-separated list, a second kind of
place beside the first.

| Situation (`ObsoleteReason`) | Title and text | Suspected |
|---|---|---|
| `OTHER_TYPE` – the name is unchanged, missing, or was added to a POI without one | "New kind of place, new business?" / "“Restaurant” became “Supermarket”. If another business has moved in, these tags are about the old one. If it is the same business, keep them. Remove:" | The tags of the business, its `name` if it is the downloaded one, and those of the old type |
| `OTHER_NAME` – the name has become a completely different one too | As for the name alone | The tags of the business and those of the old type |
| `SAME_BUSINESS` – the name was corrected or extended, or the brand of that name picked; and every POI the user added | "Left over from before?" / "“Restaurant” became “Supermarket”. These tags probably no longer fit. Remove:" | Those of the old type |

*The tags of the business* are those of the name question, with its conditions. *The tags of the old
type* (`ObsoleteTags.findOfType`) are, if their value is the same as before the change and did not
come with the new type or brand:

- keys named after the old value, with everything below them: `clothes=women` on `shop=clothes`,
  `fuel:diesel` on `amenity=fuel`;
- a second kind of place, but not `historic`;
- `healthcare:speciality`, `dispensing`, `ref:FR:FINESS`, `religion`, `denomination`, `sport`,
  `service`, `trade`, `second_hand`, `self_service`, `rooms`, `beds`;
- unless the new type serves food or drink (the `amenity` values of "menu" in
  [Links and QR codes](#links-and-qr-codes)): `takeaway`, `delivery`, `drive_through`,
  `reservation`, `outdoor_seating`, `indoor_seating`, `bar`, `brewery`, `microbrewery`,
  `website:menu`;
- unless the new type has a [cuisine](#cuisine): `cuisine`, `diet`.

Changing the type after the box was answered asks again; the rows the user had unticked stay
unticked. The cuisine chips are chosen anew for the new type, and a cuisine that a new POI got
from its name goes when the type has none.

The tags of both versions, and nothing else, are what is uploaded; conflicts need no rule of their
own, since the main tags, name and brand are
[decided together](#when-somebody-else-changes-the-same-poi) already.

### Moving

**What can be moved** is decided by the rule for what can be deleted
(`OsmElement.canBeMoved`): a node that no way and no relation refers to. A way or relation has
no single point to move, and a node that is a corner of a building would take the wall with it
– and unlike a deletion, the server would not refuse that. A POI the user added can always be
moved. For everything else the editor's Position part only explains why not.

1. "Move…" in the editor. The editor slides away and the main screen is in the placing mode with
   the pin on the POI. The POI's own marker stays where it was, so the distance is visible.
2. "Move here" brings the editor back, scrolled to where it was (`EditorSession.scroll`), now
   showing "Moved 5.1 m from where it is on the map now." "Cancel" brings it back unchanged.
3. Nothing is stored before the editor's "Save". Until then, and also later while the move is
   not uploaded, "Put back" returns the POI to where the server has it, and "Move again…"
   chooses another place.

The distance is always measured from where the server has the object, not from the last pending
position. A position equal to the server's to 7 decimals – both differences below 0.5 × 10⁻⁷
degrees, `Geo.samePosition` – is no move.

A pending move is part of the POI's pending edit ([Pending edits](#pending-edits)). Everything
the app shows uses the position the user chose (`Poi.position`): the marker and the pin, which
POIs are on the part of the map in view, the country and the brand index for the editor. "Still
here" in the preview leaves a pending move alone. Removing the POI replaces it, and the removal's Undo
brings it back.

What the upload and a later download do with a move is in [Upload](#upload) and
[Download](#download). In short: the server is asked once more whether a way uses the node, and
if one does the node stays where it is.

## Check dates

`check_date=YYYY-MM-DD` is the day somebody last confirmed on the ground that the POI exists.
The user chooses how long a check counts (`core/osm/CheckDate.kt`):

- Only `check_date` counts. `survey:date` and the object's last-edit time are ignored (the
  last-edit time has one use of its own: [Long untouched POIs](#long-untouched-pois)).
- A missing or unreadable date counts as 2020-01-01, i.e. always old. Besides `2024-05-17`, the
  shorter `2024-05` and `2024` are accepted.
- A POI **needs checking** again **60 days, 6 months or 12 months** after its date, as the user
  has chosen in the [menu](#menu-dialog) (`FreshFor`); until then it is shown as checked (green).
  The default is 60 days. The months are calendar months, and the last day
  is included: with 6 months, a POI checked on 14 June is due again on 14 December, one checked
  on 31 August on 28 February.
- For large, slow-changing places ("structures": schools, hospitals, places of worship,
  stadiums, … – `STRUCTURE_AMENITIES` and `STRUCTURE_LEISURE` in `PoiKind.kt`) it is always
  12 months (`STRUCTURE_FRESH_FOR`), whatever was chosen.
- The choice only changes what is shown and whether the check mark can be ticked. It is never
  uploaded, and pending edits stay as they are.

Three ways to set it:

1. **"Still here"** in the [preview](#main-screen) of the selected POI sets `check_date` to today. A second tap takes that back (the
   downloaded value returns). On a POI whose downloaded date is still fresh the mark is shown
   green and disabled: there is nothing to add. The same goes for a POI the user added, which
   got today's date when it was stored.
2. **"Still there ✓"** in the editor does the same.
3. **Saving any edit** in the editor also sets it: whoever edits a POI on the spot has seen it.

One addition of this app: some objects carry a date for a single tag, such as
`check_date:opening_hours`. The app never adds such a tag, but when the editor saves and the tag
it refers to was changed, an existing per-tag date is set to today as well, and when that tag
was removed the per-tag date is removed with it. Otherwise it would vouch for a value that is no
longer there.

### Long untouched POIs

An object nobody has touched for years is pointed out in yellow: a hint that
something about it is probably wrong – closed, renamed, replaced (`CheckDate.untouchedYears`, shown on [the marker](#map), in [the preview](#main-screen) and
at the top of [the editor](#poi-editor)).

A POI is pointed out when both are true:

1. **Its last edit on the server is 1825 days (365 × 5, `UNTOUCHED_AFTER_DAYS`) or more ago.**
   This is the `timestamp` of the object itself, the day taken in UTC. Any edit counts, not only
   one to `check_date`: whoever corrected the opening hours last year has looked at the place.
   For a way it is the way's own timestamp; moving its nodes does not change it.
2. **It still needs checking**, by the rule above and with the user's pending changes applied.
   An object edited that long ago cannot carry a younger `check_date`, so this second condition
   is about the user: "Still here" or saving in the editor takes the ring of the marker and
   the yellow line of the preview away at once, before anything is uploaded, and taking the check
   back brings them back.

The number of years shown is the number of days divided by 365, rounded (5.4 years → "5
years"). An object without a readable timestamp, and a POI the user
added, are never pointed out. The kind of place makes no difference: a church is pointed out
after five years like a shop, although it needs checking less often.

## Cuisine

`cuisine` says what a place serves: `cuisine=burger`, `cuisine=italian;pizza`. The rules and
value lists are in `core/cuisine/Cuisine.kt`, the UI in `ui/CuisineEditor.kt`. The design is
this app's own.

### Where it is offered

The editor has a "Cuisine" section when the object's main key is `amenity` – with or without a
lifecycle prefix, so also for a closed place – and its value is `restaurant`, `fast_food`,
`cafe` or `food_court`. On every other object the tag can still be edited under "All tags".

### What the user sees

A row of chips that wraps over as many lines as it needs:

1. the values the object already has, selected (filled, with a tick);
2. up to 12 suggestions for this kind of place, 14 for a restaurant (see
   [Suggestions](#suggestions));
3. a chip "More…" with a magnifier.

One tap selects a chip, another tap deselects it, and several can be selected. The row is fixed
while the editor is open: chips neither move nor disappear when they are tapped. A value chosen
in the full list that has no chip yet gets one at the end.

"More…" opens a dialog that takes 92 % of the screen width and 88 % of its height (less when the
keyboard is showing): the title "Cuisine", a search field with the hint "Search, e.g. burger or
thai" and a clear button, the list, and "Done". Each row is a checkbox, the label, and on the
right the tag value in small monospaced type. Ticking a row changes the tags at once; "Done"
only closes the dialog.

- Without search text the list has the headings "Selected" (when there is a selection), "Food"
  and "Country or region".
- With search text it shows the matches in ranked order, without headings (see
  [Search](#search)). Only when nothing matches, one row "Add “savoyard”" offers what was typed
  as a value; tapping it adds the value and empties the search field. It is not offered next to
  matches, because half a word ("chi") would too easily end up as a value.

### The tag value

- **Reading:** split at `;`, trim each part, drop empty parts and repeats.
- **Writing:** the values joined with `;`, no spaces. Values the object had keep their order;
  a new one is added at the end. When the last one is deselected the tag is removed.
- A value that is on the object but not in the app's lists is kept and shown like any other.
- Text typed by hand becomes a value like this (`Cuisine.normalize`): `;` becomes a space, the
  ends are trimmed, everything is lower-cased independently of the device language, and each
  run of spaces becomes `_`. "Hot Pot " → `hot_pot`.
- As everywhere in the editor, nothing is stored until Save.

### Value lists

Two groups, the ones the OSM wiki distinguishes: **Food** (what is on the plate, 62 values:
`pizza`, `burger`, `coffee_shop`, `sandwich`, `chicken`, `kebab`, `sushi`, …) and **Country or
region** (where the cooking comes from, 75 values: `regional`, `chinese`, `italian`, `mexican`,
`japanese`, `indian`, …). Both are ordered by how often the value is used in OpenStreetMap, most
used first. The counts come from taginfo
(`https://taginfo.openstreetmap.org/api/4/key/values?key=cuisine`, sorted by count, read on
2026-12-14). The last 3 food values and the last 15 region values were not among the 230 most
used and follow in no particular order. The lists are the constants `FOOD_VALUES` and
`REGION_VALUES`; copy them as they are.

**Labels.** The value with `_` turned into a space and a capital first letter (`fish_and_chips`
→ "Fish and chips"), also for values that are not in the lists. Eight values have their own
label:

| Value | Label |
|---|---|
| `crepe` | Crêpe |
| `friture` | Fries (friture) |
| `heuriger` | Heuriger (wine tavern) |
| `buschenschank` | Buschenschank (wine tavern) |
| `hotpot` | Hot pot |
| `tex-mex` | Tex-Mex |
| `middle_eastern` | Middle Eastern |
| `latin_american` | Latin American |

### Suggestions

`Cuisine.quickPicks(tags, countryCode)` gives the chips of step 2 above. Each kind of place has
its own hand-picked list (`QUICK_PICKS`):

| `amenity` | Suggested, in this order |
|---|---|
| `restaurant` | regional, pizza, italian, chinese, japanese, sushi, burger, indian, mexican, thai, asian, lebanese, moroccan, seafood, steak_house, french, kebab, vietnamese, korean, greek, american, noodle, barbecue |
| `fast_food` | burger, pizza, kebab, sandwich, chicken, sushi, fish_and_chips, tacos, noodle, hot_dog, friture, crepe, mexican, asian, chinese, indian, bagel, donut, salad, wings |
| `cafe` | coffee_shop, ice_cream, bubble_tea, cake, tea, dessert, crepe, breakfast, sandwich, donut, juice, bagel, pancake, waffle, frozen_yogurt, brunch |
| `food_court` | pizza, burger, chinese, sandwich, chicken, japanese, mexican, indian, asian, sushi, kebab, noodle, thai, korean, italian, ice_cream |

For a restaurant, the cuisine of the country it stands in is put first: "French" in France. The
map from country to cuisine (`LOCAL`, 57 countries) is hand-made; the country is the `cc` of the
first region of `regions.jsonl` that contains the POI (`RegionIndex.countryAt`), so no extra
data is needed. Values the object already has are left out, and the first 12 of the rest are
shown (`QUICK_PICK_COUNT`), for a restaurant the first 14 (`RESTAURANT_QUICK_PICK_COUNT`). The
lists are longer than that so that the row stays full when some are already selected.

### From the name

When a **new** POI (`isNew`: not on the server yet) of a kind that has the Cuisine section gets
a name, the name may set `cuisine` (`Cuisine.fromName`, called from `EditorSession.followName`):

| Word in the name | `cuisine` |
|---|---|
| crêperie, crêperies | `crepe` |
| bistro, bistros, bistrot, bistrots | `french` |

- The name is split into words at anything that is not a letter or digit, and each word is
  compared after simplifying it as for name suggestions (no accents, lower case): "CREPERIE",
  "Crêperie-Grill" and "Le Bistrot d'Antoine" match; "Bistronomie" does not. Several matches
  give several values, in the order of the words.
- It runs whenever the name changes: typing, a picked or confirmed brand, values read by the AI
  scanner, removing the `name` tag, and when the editor opens.
- The app only touches a `cuisine` that is empty or that it set itself this way; it follows the
  name, so "Le Bistrot" → `french`, then "Chez Lila" → the tag is removed again. A cuisine set by
  a brand or present before is left alone. Once the user taps a cuisine chip, or edits or removes
  `cuisine` under "All tags", the name no longer changes it while the editor is open.
- Existing POIs are never changed this way.

### Search

`Cuisine.search(query)`. Query and candidates are simplified as for name suggestions
(`NsiText.simplify`: no accents, no punctuation, lower case). Every value can be found under
its label, the later words of its label ("chips" for "Fish and chips"), the value itself, and
its synonyms. Synonyms are words people type when they mean the value; 25 values have some
(`SYNONYMS`), for example `bbq` → barbecue, `doner` → kebab, `boba` → bubble_tea, `fries`,
`frites`, `chips` → friture, `english` → british.

A value matches when one of these texts starts with the query. Order of the result:

1. the value whose label is exactly the query;
2. values whose label starts with it;
3. the other matches.

Within each step the order of the lists is kept: food before regions, most used first. So "chi"
gives Chicken, Chinese, Fish and chips, Fries (friture), Fried chicken. An empty query gives
every value.

## Opening hours

Model and syntax are in `core/hours/OpeningHours.kt`, the UI in
`ui/OpeningHoursEditor.kt`.

### What the user sees

Each rule of the `opening_hours` value is one row: a clock icon, the days ("Mo-Fr"), and one
line per time range ("09:00 — 18:00"), with a ✕ to delete. Days, opening time and closing time
are each tappable and open the matching dialog. Under the ranges is "Add time span" (for a
lunch break: a second range on the same days).

A rule for one day of the year is a row of the same kind, with the day as the tag has it
("Dec 25", "Nov Th[4]") where the weekdays are. That day is plain text and cannot be tapped: to
change it, the rule is deleted and entered again. Its times work as in any other row.

"Add opening hours" starts three dialogs in a row:

1. **"Working days"** – a checkbox per weekday, in the order of the device's locale. For the
   first rule Monday to Friday are ticked; for later rules, the days no rule mentions yet.
   Buttons: Open 24/7 / Cancel / Next. "Open 24/7" ends the flow with the rule `24/7`. Public
   holidays are not offered (users found the box confusing); a rule read with `PH` keeps it when
   its days are changed. Tapping the days of an existing rule opens the same dialog, with Save
   in place of Next; there "Open 24/7" replaces that rule with `24/7`.

   Under the weekdays of a new rule, when there is a day of the year to offer (see
   [Days of the year](#days-of-the-year)): a line, the words "Or one day, every year:" and a
   chip per day – "December 25" or "25 December", as the language of the device writes a date,
   and "Thanksgiving". A tap on a chip goes straight to the next dialog, for a rule about that
   day alone; what is ticked among the weekdays is dropped. The chips are not there when the
   days of an existing rule are changed.
2. **"Opening at"** – a time picker starting at 09:00 (12- or 24-hour following the system
   setting). Buttons: Closed / Cancel / Next. "Closed" ends the flow with a rule that says the
   place is closed on those days (`Su off`, `Dec 25 off`).
3. **"Closing at"** – a time picker starting at 18:00. Buttons: Cancel / Save.

For a day of the year both time dialogs have a second line under the title, "December 25, every
year" – also when a time of an existing rule is changed.

Nothing changes until the last dialog is confirmed; cancelling at any step leaves the value as
it was.

### Days of the year

A notice on the door in December says "closed on 25 December and 1 January, on the 24th until
4 pm". The "Working days" dialog offers such days as chips, so that they are entered in the
same three steps as a weekday. The rule is in `core/hours/HolidayDays.kt`.

| Where the POI is | Days |
|---|---|
| Anywhere | 24 December, 25 December, 31 December, 1 January |
| France (`fr`) | also 1 May and 14 July |
| United States (`us`) | also 4 July and Thanksgiving, the fourth Thursday of November |

- The country is the one of the POI's position, from the regions file of the
  [name suggestions](#name-suggestions) (`RegionIndex.countryAt`, the same lookup that picks
  the local cuisine). Overseas territories count as their country: Guadeloupe is `fr`, Puerto
  Rico `us`.
- A day is offered **from one month before it until 14 days after it**, both ends included:
  25 December from 25 November to 8 January. That is when the notice hangs on the door, and
  after the first of two days named on it the notice is still there. For a day that moves, the
  dates are those of the year at hand: Thanksgiving is 26 November in 2026 and 25 November in
  2027.
- A day that already has a rule of its own in the value is not offered. Rules kept as written
  are not looked into: `Dec 25,Jan 01 off` does not take the two chips away.
- The chips are in the order of their dates, the nearest first.
- Outside these weeks, and for any other date, there is nothing to tap: such a rule is typed
  under "All tags".

What is stored is a rule for **every year** (`Dec 25 off`), never one with the year in it
(`2026 Dec 25 off`), which would be wrong a year later. So the chip is for what the place does
each year, not for a closure of this winter only – the reason for the words "every year" in the
dialogs. Nothing is ticked or suggested by itself: plenty of places are open on these days.

### Choices made on purpose

- **Nothing is lost.** A rule the form has
  no controls for is shown as text with the note "Kept as written. Edit it under “All tags”."
  and written back exactly as it was.
- **Untouched values are never rewritten.** The tag changes only when the user edits a rule;
  then the whole value is regenerated.
- Later rules pre-select the days that are still free.
- "Closed on these days" and "Open 24/7" can be entered. Public holidays cannot; existing `PH` days are read, shown and kept.
- A single date is offered in place of "public holidays": it says no more than the notice on
  the door does, where `PH off` would claim every public holiday of the country, and apps
  without a list of holidays (CoMaps, Organic Maps) ignore `PH` but read a date.
- **Days of the year are written last**, whatever the order of entry. In the syntax a rule
  replaces what the rules before it say about its days: `Dec 25 off; Mo-Sa 09:00-19:00` is open
  on 25 December unless that is a Sunday. A value read in that order is put right the next time
  a rule is edited.
- A closing time of 00:00 is stored as `24:00`.

### Model

A value is a list of rules separated by `;` (a `;` inside a quoted comment does not split).
Each rule is one of:

- `WeekdayRule` – a set of weekdays (0 = Monday … 6 = Sunday), a "public holidays" flag, and
  either a list of time ranges or the flag "closed". Times are minutes since midnight; an end
  may exceed 24:00 (`26:00` = 1560).
- `DateRule` – one day of the year, and either a list of time ranges or the flag "closed". The
  day (`YearDay`) is a date, `DateOfYear(month, day)` for `Dec 25`, or a counted weekday,
  `NthWeekday(month, weekday, nth)` for `Nov Th[4]`, with `nth` from 1 to 5, or -1 for the last
  one of the month. Both give the date they fall on in a year, or none: 29 February outside a
  leap year, a fifth Thursday in a month that has four.
- `RawRule` – the original text, for everything else.

`WeekdayRule` and `DateRule` are the two kinds of `TimedRule`, which is what the time dialogs
and a row work with: time ranges or "closed", and a copy of the rule with other times.

**Reading.** `24/7` is all seven days from 00:00 to 24:00. Otherwise a rule is a `WeekdayRule`
only if it consists of exactly: optional days, optional time ranges, optional `off` or `closed`.

- Days: `Mo`…`Su` (any letter case), ranges `Mo-Fr` (a range walks forward, so `Sa-Mo` is
  Saturday, Sunday, Monday), `PH`, joined by commas. No days means every day.
- Times: `H:MM-H:MM`, joined by commas. Start at most 24:00, end at most 48:00.
- Spaces around `,` and `-` are ignored.
- Not accepted, and therefore kept as `RawRule`: anything with a comment, months, week numbers,
  `sunrise`, `||`, open-ended `10:00+`; days without times (`Mo-Fr`), `off` without days, and
  times together with `off`.

A rule that is not a `WeekdayRule` is a `DateRule` if it consists of exactly three words: a
month, a day, and either time ranges or `off`/`closed`.

- Month: `Jan`…`Dec`, any letter case.
- Day: a number of one or two digits that the month has (`Feb 29` yes, `Feb 30` no), or a
  weekday with its count in brackets, `Th[4]`, `Mo[-1]`; the count is 1 to 5 or -1.
- Times as for weekdays.
- Still kept as `RawRule`: a range or a list of dates (`Dec 24-26 off`, `Jan 01,Dec 25 off`), a
  date with a year or a colon (`2026 Dec 25 off`, `Dec 25: off`), a date without times or
  `off`, `easter`, and a month before weekdays (`Apr-Oct Mo-Su 10:00-18:00`).

**Writing.** Rules are joined with `"; "`, first every rule that is not a `DateRule`, in the
order they have, then the `DateRule`s, in the order they have.

- Days are listed Monday first. Three or more consecutive days become a range, two do not
  (`Mo,Tu`), and a range never wraps past Sunday. `PH` comes last: `Mo-We,Sa,PH`.
- Times as `HH:MM-HH:MM`, joined by commas without spaces.
- A closed rule is `<days> off`.
- A day of the year is the month, a space, and the day of the month with two digits (`Jan 01`,
  `Dec 25`) or the weekday with its count (`Nov Th[4]`); then the times or `off` as for
  weekdays. Two digits is how the reference parser of the syntax (opening_hours.js) writes a
  date; one digit is read too.
- All seven days, no holidays, one range 00:00–24:00 is written `24/7` when it is the only rule
  of the value. With another rule beside it, it is `Mo-Su 00:00-24:00`: `24/7; Dec 25 off` is a
  value that the reference parser warns about. With the other rule deleted it is `24/7` again.
- With no rules left, the tag is removed.

**Closing time from the picker.** 00:00 becomes 24:00. Any other time at or before the opening
time is stored as picked, which the syntax reads as "until that time the next morning"
(`22:00-02:00`).

### From a photo

What the AI scanner hands back is not trusted to be `opening_hours` syntax. The models – above
all Gemini Nano – copy the sign at times, and the OCR fallback always does (it copies the sign's
lines). So before a value is shown in the review, and again when what the review holds is stored,
`PoiExtractionNormalizer.cleanOpeningHours` passes it through `SignHours.toOpeningHours`
(`core/hours/SignHours.kt`), which rewrites what it understands and keeps the rest as written.
Two values from the field:

| Returned by the model | Shown and stored |
|---|---|
| `Mo-Sa 11h-13h/14h-19h` | `Mo-Sa 11:00-13:00,14:00-19:00` |
| `Mo-Fr 12h-15h; 18h-22h; Week End 18h-22h` | `Mo-Fr 12:00-15:00,18:00-22:00; Sa,Su 18:00-22:00` |

**What the models are asked for.** Both prompts (for the photo and for the OCR text) carry the
same lines, `PoiExtractionPrompt.OPENING_HOURS_RULE`. They spell out the syntax of the
[wiki](https://wiki.openstreetmap.org/wiki/Key:opening_hours) where the models went wrong:
English day codes whatever the language of the sign; times as `hh:mm` with a colon and two
digits, never `h`, `am` or `pm`; two ranges on the same days joined by a comma in one rule, never
by `/`, "and" or `;`; rules for different days separated by `; `, each starting with its days;
`Su off` for a closed day; `24/7`. The description of the field in Gemini Nano's output schema
(`ExtractedPoiSchema`) says the same in one sentence.

**The repair**, step by step:

1. Typographic dashes become `-`.
2. Day names become `Mo`…`Su` and the word for "closed" becomes `off` (`DayNames.toEnglish`, see
   "Day names" below).
3. The value is cut into parts at `;` and at line breaks, except inside a quoted comment.
4. Each part is read as a row of words from the table below, accents and letter case ignored. A
   part is understood when every word is in the table and together they are `[days] [times]`,
   `[days] off`, `off [days]` or days alone – or several such rules one after the other. Any
   other part is kept as written (trimmed, several spaces as one): months, week numbers,
   `sunrise`, a comment, `10:00+`, `||`, an hour above 24, times followed by `off`, a word that
   is not in the table.
5. A part with times but no days continues the part before it: its ranges are added to that
   rule. Read as written, `Mo-Fr 12:00-15:00; 18:00-22:00` would mean "every day 18:00–22:00"
   and nothing else, because a rule after `;` replaces the earlier ones on its days. In the same
   way `off` alone closes days that stood alone on the line before. Neither is done after a
   closed rule or after a part kept as written. Times alone at the start of the value mean every
   day.
6. Understood rules are written by the editor's writer (see "Writing" under
   [Model](#model)): `09:00`, `Mo,Tu`, `Sa,Su`, commas without spaces, `24/7`. The parts are
   joined by `; `.

| Word | Read as |
|---|---|
| `Mo`…`Su`, in exactly this spelling (step 2 has written every day it knew that way) | One day |
| week-end, week end, weekend(s), Wochenende, fine settimana, fin de semana, fim de semana, fin de semaine | Saturday and Sunday |
| weekday(s) | Monday to Friday. "En semaine", "werktags", "feriali" and "laborables" are not read: they can include Saturday |
| every day, daily, tous les jours, tutti i giorni, todos los días, todos os dias, täglich, jeden Tag, dagelijks, elke dag, alle dagen, `7j/7`, `7/7`, 7 jours sur 7 | All seven days |
| `PH`, public holiday(s), bank holiday(s), jour(s) férié(s), Feiertag(e), festivi, festivos, feriados, feestdagen | Public holidays |
| `9:30`, `9.30`, each also followed by `h`, `Uhr`, `uur` or `u` | A time |
| `11h`, `11h30`, `11 h 30`, `9 Uhr`, `9u30`, `9 heures`, `9 hrs` | A time |
| `5pm`, `5 PM`, `5 p.m.`, `9:30 am` | A time on the 12-hour clock: 12 am is 00:00, 12 pm is 12:00 |
| Four digits from `0000` to `2459` | A time: `0930` |
| One or two digits | An hour, but only as one end of a range: `9-18` |
| noon, midday, midi | 12:00 |
| midnight, minuit | 00:00 as an opening time, 24:00 as a closing time |
| `24h/24`, `24/24`, 24 heures sur 24 | The range 00:00–24:00 |
| `24/7` | All seven days, 00:00–24:00 |
| `-`, to, till, until, thru, through, à, au, aux, al, alle, às, bis, tot, tot en met, t/m, jusqu'à | Between two days or two times: a range |
| `,`, `/`, `&`, `+`, et, and, und, e, y, en | Between two days: a list. Between two ranges: both apply. Between two rules: nothing more than a separation |
| off, closed | Closed |
| `:`, `.`, `=`, du, de, des, le, les, la, from, von, vom, dal, dalla, dalle, del, van, das, dos, da, open, ouvert(e/s), geöffnet, aperto, abierto, aberto, geopend | Nothing: skipped |

Details of step 4:

- A range of days walks forward as in the editor's reader (`Sa-Mo` is Saturday, Sunday, Monday);
  only a single day can be one of its ends.
- A range of times needs both ends, a start of at most 24:00 and an end of at most 48:00. A
  closing time of 00:00 is written `24:00`, as from the editor's time picker.
- Ranges of one rule follow each other with a separating word or with nothing between them
  (`9h-12h 14h-18h`). A separating word may also stand between the days and the first range.
- One "am" or "pm" serves both ends when both hours are 1 to 12 (12 counts as 0 in the
  comparisons). At the end (`9-5pm`): the start is in the same half of the day if its hour is
  smaller than the end's, otherwise in the other half – `9-5pm` is `09:00-17:00`, `1-5pm`
  `13:00-17:00`, `10-12pm` `10:00-12:00`. At the start (`9am-5`): the end is in the same half if
  its hour is larger, otherwise in the other half – `9am-5` is `09:00-17:00`, `8pm-2`
  `20:00-02:00`.
- The days may come after the times when the part is nothing but times, then days:
  `24h/24 7j/7`, `9h-19h tous les jours`.
- Several rules in one part (`Mo-Fr 9h-12h, Sa 10h-14h`): only the first may lack days. They are
  separated by `; ` when that cannot change the meaning – they share no day and no range runs
  past midnight – and when one of them is `off`. Otherwise they stay joined by `, `, which in
  the syntax adds hours where `;` replaces them: `Mo-Sa 09:00-12:00, We 15:00-18:00` and
  `Mo-Th,Su 11:00-03:00, Fr,Sa 11:00-05:00` stay as they are, and the editor shows such a pair
  as one rule kept as written.

A value made only of rules the editor reads, in the spelling of the editor's writer, comes back
unchanged, and repairing twice gives the same result as once.

**The review** shows the repaired value in the field "Opening hours (OSM)". The line under it
reads "Parsed cleanly as OpenStreetMap opening_hours." when every rule of what the field holds
is one the editor reads – a rule for a day of the year (`Dec 25 off`) is one of them since
2026-12-27 – otherwise "Could not fully parse as weekday rules; review before saving." (until
2026-12-22 one readable rule was enough for the first). What the user types
there is repaired in the same way when it is stored.

**Day names.** `DayNames.toEnglish` (`core/hours/DayNames.kt`) rewrites day names in English,
French, Italian, Spanish, German, Dutch and Portuguese – two-letter and three-letter forms, full
names, with or without accents and a trailing dot – into `Mo`…`Su`, and the word for "closed"
into `off`. It leaves everything else as it is, and drops the spaces around a `-` between two
days or two times.

Some abbreviations mean different days depending on the language (`Di`: Sunday in French,
Tuesday in German and Dutch; `Do`: Sunday in Italian and Spanish, Thursday in German and Dutch;
`Ma`: Tuesday in French, Italian and Spanish, Monday in Dutch). The whole value is therefore read
in one language: the one that knows the most of its words, with ties going to the first in the
order English, French, Italian, Spanish, German, Dutch, Portuguese. A value already in English
comes back unchanged.

## Links and QR codes

Shops, restaurants and cafés print QR codes that lead to their website, their menu or their
Instagram page. The app scans such a code and stores the link on the POI, in the editor or
straight from the POI's preview ([From the preview](#from-the-preview)). A link copied in
another app – the place's Instagram page open in the browser, "Copy link" in the network's own
app – is pasted with one tap and goes the same way, see [Pasting a link](#pasting-a-link). The
rules are in `core/links/Links.kt`; reading the code is `data/QrDecoder.kt`, following the link
`data/LinkResolver.kt`, the UI `ui/QrScanner.kt` and `ui/LinksEditor.kt`.

The steps are: follow the link, cut off tracking parameters, recognise the social network,
choose between website and menu, show what will be stored, and write to the key the object
already uses.

### Where it is offered

In the preview of the selected POI: the button "QR" beside "Still here", for a scan with the
editor closed. What differs there is in [From the preview](#from-the-preview).

In the editor of every POI, in two places:

- the button "QR" in the bar at the bottom, beside the button that saves (its icon is a QR code
  inside a viewfinder; "Scan QR code" for screen readers), so that a scan is one tap away from
  the opened POI;
- the section "Website and social media", between Opening hours and Status: one row for each
  link the object has, and under them an outlined button "Scan QR code" and, beside it, an
  outlined button "Paste link" with a clipboard icon (see [Pasting a link](#pasting-a-link)).
  The two stand one under the other where large type leaves no room for both in a line.

A row shows the kind of link ("Website", "Menu", "Instagram"…, in a column 92 dp wide), the
value without `https://`, `www.` and a closing slash (`Links.display`) on one line – in bold
when it differs from what was downloaded – and a cross ("Remove this link") that takes the tag
off the POI. Tapping the row opens the link in the browser
(see [Opening a stored value](#opening-a-stored-value)). Rows are in the order of the table in
[Kinds of link](#kinds-of-link); an object that carries both keys of a kind gets a row for each.

There is no field for typing a link: that is done under "All tags".

### The scanner

A black layer over the whole editor, shown while the scan state is `Camera`:

- the live camera picture, filling the screen (cropped rather than letterboxed);
- a white frame to aim with: a square with sides of 68 % of the shorter screen side, corners
  rounded by 24 dp, line 3 dp. It is only a guide – a code is read wherever it is in the picture;
- "Point the camera at a QR code" at the bottom;
- a cross at the top left ("Close the scanner"); the system's back gesture closes it too;
- at the top right, only when the camera has a light, a toggle for it ("Light").

The clock and battery in the status bar turn white while the layer shows. Opening the scanner
takes the keyboard away first.

The first code that can be read ends the scan, without a tap. The camera runs only while the
layer is on screen.

**Permission.** The manifest declares `android.permission.CAMERA` and
`<uses-feature android:name="android.hardware.camera.any" android:required="false" />`, so a
device without a camera can still install the app. The permission is asked for when the scanner
first opens, not at app start. After a refusal the layer says "To scan a QR code, the app needs
to use the camera." with the buttons "Allow the camera" (asks again) and "Open the app's
settings" (for when the system no longer asks). Coming back from the settings with the
permission granted starts the camera. When the camera cannot be started: "The camera could not
be started."

**Reading.** The back camera is used, the front one when there is no other. Frames of about
1280 × 720 pixels go to one background thread; a frame that arrives while the previous one is
still being examined is dropped. (The library's default of 640 × 480 is too coarse for a small
code on a far wall.) Of each frame only the brightness is used – plane 0 of the YUV picture,
copied row by row because rows can be padded. `QrDecoder.decode(luminance, width, height)`
gives it to ZXing's `QRCodeReader` with the hybrid binarizer and the "try harder" hint, and when
that finds nothing, once more with light and dark swapped: light codes on a dark ground are
against the standard but common on dark menus and windows. Only QR codes are looked for.

Like the location code, this needs no Google Play services.

### What a code may hold

`Links.read(text)` sorts the text of the code into three cases.

| The text | What happens |
|---|---|
| Starts with `WIFI:` (in any case) | Dialog "No link in this QR code": "It is for joining a Wi-Fi network. There is nothing in it for the map." The text holds the password and is never shown |
| Is a web address | It is tidied and followed, see below |
| Anything else: a phone number, a contact card, plain text | Dialog "No link in this QR code": "It holds:" and the first 300 characters, monospaced, on at most 8 lines |

Both forms of the dialog have "Scan again" and "Close".

A web address is accepted in these forms, after white space around it is trimmed and a label
`URL:` or `URLTO:` (in any case) in front of it is removed:

- starting with `http://` or `https://`, in any case;
- without a scheme, when it reads as a domain with or without a path (`bistro.example/menu`);
  `https://` is then put in front.

Not accepted: any other scheme (`tel:`, `mailto:`, an app link), white space inside, a user
name or password before the host.

Tidying: scheme and host are lower-cased, path and query are left as they are; tracking
parameters are removed; a `?` or `#` with nothing after it is dropped.

**Tracking parameters.** A query parameter is removed when its name is in the list in
`core/links/TrackingParams.kt` – 210 names such as `fbclid`, `gclid`, `igshid`, `mc_cid`,
compared exactly, capitals included – or when it starts with `utm_` in any case. The other parameters keep their order:
`https://bistro.example/menu?utm_source=table&id=4` becomes `https://bistro.example/menu?id=4`.
The website link copied from a place's Instagram profile,
`https://bistro.example/?utm_source=ig&utm_medium=social&utm_content=link_in_bio&fbclid=PAb21j…`
(a click id of some 180 characters), becomes `https://bistro.example/`.

They are removed twice: from the scanned or pasted address before it is followed, so that a
click id is not sent on, and from the address that is stored, because a forwarder may add its
own on the way (see [Where the link leads](#where-the-link-leads)). The website the AI scanner
reads off a sign goes through `Links.read` too. A value typed or pasted under "All tags" is
stored as it is written: that is the place for a link the rules get wrong.

The list has three sources, last read on 2026-12-28:

- `_data/params.csv` of https://github.com/mpchadwick/tracking-query-params-registry, without
  five names short enough to select the page on other sites (`?cid=4`): `pp`, `kb`, `cid`,
  `sid`, `adid`;
- `brave-lists/query-filter.json` of https://github.com/brave/adblock-lists, the list the Brave
  browser uses: its rule for every site, and from its rules for single sites `igsh`, `igshid`
  (Instagram), `si` (YouTube), `ref_src` and `ref_url` (X), which the app removes on every
  site. Not taken from those rules: `stkn`, `a`, `s`, `t`;
- the four names Brave removes everywhere but on pages for unsubscribing
  (`components/query_filter/browser/utils.cc` in brave-core): `ck_subscriber_id`, `h_sid`,
  `h_slt`, `mkt_tok`. They name the reader of a newsletter, and no such page belongs on the
  map.

To bring the list up to date, read the two files again and add what is new; the test
`trackingParametersAreCutOffAndOthersKept` holds the number of names.

### Pasting a link

"Paste link" takes what the clipboard holds at the moment of the tap. The app looks at the
clipboard at no other time; Android 12 and later shows its own short note that the app pasted
from it when the text was copied in another app.
The first item of the clipboard is read as text (`ClipData.Item.coerceToText`: a copied link
that is not plain text, a URI for instance, gives its address). The tap also leaves the name
field, which takes the keyboard away.

`Links.pasted(text)` gives the web address in that text, or none:

| The text | The address |
|---|---|
| Is a web address in one of the forms a QR code may hold it (see [What a code may hold](#what-a-code-may-hold)): with or without `https://`, in capitals, after `URL:` | That address, tidied the same way |
| Holds other words too, as "Share" writes it in many apps: `Le Troquet on Example: https://example.com/troquet.` | The first address in it that starts with `http://` or `https://` (in any case) and runs to the next white space, tidied the same way. What closes the sentence is cut off its end first: any of `.` `,` `;` `:` `!` `?` `"` `'` `”` `’` `»` `>`, and a `)` or `]` when the address has no `(` or `[` of its own, so that `https://en.wikipedia.org/wiki/Troquet_(bar).` loses the full stop only. An address that is refused (a password before the host) is passed over for the next one |
| Anything else: nothing, plain words, a Wi-Fi code, an address without `https://` among other words | None |

With an address, everything goes on as after a scan: "Checking the link" while it is followed
(see [Where the link leads](#where-the-link-leads)), then "Add this link?" (see
[Adding the link](#adding-the-link)). The kind is recognised the same way, so a pasted
Instagram link is stored under `contact:instagram` as the account name:
`https://www.instagram.com/le_troquet/profilecard/?igsh=…` gives
`contact:instagram=le_troquet` (see [Kinds of link](#kinds-of-link) for the other networks and
for the object that already uses the key `instagram`).

Without one, a dialog "No link to paste" under a clipboard icon: "The clipboard holds no web
address. Copy the link to the place's website, menu or social-media page first, then tap
“Paste link” again." and "OK". What the clipboard does hold is not shown – it may be a
password – and goes nowhere.

### Where the link leads

What is printed is often not the place's own address but that of a link shortener or of the
service that made the code. So the link is followed before it is offered. Meanwhile a dialog
"Checking the link" shows a spinner and "Finding out where bistro.example/menu leads…", with
"Skip" (offer the link as it is in the code) and "Cancel".

`LinkResolver.follow(url)` returns the *chain*: the scanned address followed by every address
it was sent on to.

- Each address is asked with `HEAD`: only headers travel, nothing is downloaded, no cookies are
  kept. The request carries the app's User-Agent.
- The HTTP library's own redirect following is switched off, so that every hop is seen. A hop
  is an answer 301, 302, 303, 307 or 308 with a `Location` header, which may be relative to the
  address asked. A `Location` that is not `http` or `https` (an app-store link) ends the chain.
- **`https` first.** An `http://` address without a port of its own is first asked as
  `https://`. When that answers with a status below 400, the `https` address joins the chain as
  if the server had redirected to it, and its answer is used (it is not asked twice).
  Otherwise the `http` address itself is asked. On a phone that request fails at once, because
  the app does not allow unencrypted traffic, and the chain ends there. Many printed codes still
  say `http://` although the site moved to `https` long ago; without this step none of them
  could be followed.
- At most 4 further addresses (`MAX_REDIRECTS`), at most 2.5 s for each
  request (`HOP_TIMEOUT_MS`). An address that was already in the chain ends it.
- Any failure – no network, a timeout, an error status, a server that does not answer `HEAD` –
  ends the chain where it is. None is shown as an error: the link is offered as far as it could
  be followed.

`Links.settle(chain)` then picks the address to store: **the first address on the site where
the chain ends.** Two addresses are on the same site when their hosts are equal, a leading
`www.` aside.

- A redirect to another site means the earlier address was only a forwarder. What is behind it
  gets stored.
- What a site does within itself – sending on to a language version, a login page, this
  season's menu file – is its own business. The address that was printed will stay valid for
  longer than the one it leads to today.
- One exception: when the next hop is the same host over `https`, the stored address gets
  `https`.
- Tracking parameters are removed from the result too.

| Chain | Stored |
|---|---|
| `https://qr.example/x9` → `https://bistro.example/` → `https://bistro.example/fr/` | `https://bistro.example/` |
| `http://bistro.example/menu` → `https://bistro.example/menu` | `https://bistro.example/menu` |
| `http://short.example/x` → `https://short.example/x` → `https://bistro.example/` | `https://bistro.example/` |
| `https://bistro.example/menu` → `https://bistro.example/files/menu-2026.pdf` | `https://bistro.example/menu` |
| `https://example.com` → `https://www.example.com/fr/` | `https://example.com` |

When the stored address is on another site than the scanned one, the next dialog says so and
offers the scanned address instead.

**What leaves the phone.** Following a link contacts the server named in the code and those it
forwards to, as opening the link in a browser would, but without cookies and without loading
the page. It happens right after the scan, without a question; "Skip" stops it, though the
first request has usually left by then. Nothing about the POI or the user is sent. A pasted
link is followed the same way, right after the tap on "Paste link"; clipboard text without a
web address in it is sent nowhere.

### Kinds of link

| Kind, as shown | Key | Other key | Recognised from | Value stored |
|---|---|---|---|---|
| Website | `website` | `contact:website` | Any link that is none of the others | The address |
| Menu | `website:menu` | – | The user's choice, see below | The address |
| Facebook | `contact:facebook` | `facebook` | `facebook.com/NAME`, `/profile.php?id=DIGITS`, `/groups/X`, `/p/X`, `/people/NAME/ID`, `/pages/NAME/ID` | `https://www.facebook.com/` + that path |
| Instagram | `contact:instagram` | `instagram` | `instagram.com/NAME`; the name has 1–30 letters, digits, `.` or `_` | `NAME`: the account name alone, without the address and without `@` |
| X (Twitter) | `contact:twitter` | `twitter` | `x.com/NAME` or `twitter.com/NAME`; 1–15 letters, digits or `_` | `https://x.com/NAME` or `https://twitter.com/NAME`: the domain that was scanned |
| TikTok | `contact:tiktok` | `tiktok` | `tiktok.com/@NAME` | `https://www.tiktok.com/@NAME` |
| YouTube | `contact:youtube` | `youtube` | `youtube.com/@HANDLE`, `/channel/ID`, `/c/NAME`, `/user/NAME` | `https://www.youtube.com/` + that path |
| LinkedIn | `contact:linkedin` | `linkedin` | `linkedin.com/company/X`, `/school/X`, `/in/X` | `https://www.linkedin.com/` + that path |
| Telegram | `contact:telegram` | `telegram` | `t.me/NAME` or `telegram.me/NAME`; a letter, then at least 3 letters, digits or `_` | `https://t.me/NAME` |
| WhatsApp | `contact:whatsapp` | `whatsapp` | `wa.me/DIGITS`, `whatsapp.com/send?phone=DIGITS` (also `api.whatsapp.com`); at least 7 digits, with or without `+` or `%2B` in front | `+DIGITS` |

- A domain matches itself and its subdomains (`m.facebook.com`), not a longer name that ends
  the same way: `netflix.com` is not `x.com`.
- The first part of the path must not be a page of the network itself – a post, a share
  dialog, a login page. The lists are `INSTAGRAM_PAGES` (`p`, `reel`, `explore`, `accounts`…),
  `FACEBOOK_PAGES`, `TWITTER_PAGES` and `TELEGRAM_PAGES` in `Links.kt`. Such a link is offered
  as an ordinary website link.
- Whatever follows the profile – more path, a query, a closing slash – is dropped.
- The profile is looked for in the addresses of the chain from the stored one onward, and the
  first match counts. `instagram.com/bistro` stays that profile when Instagram answers with a
  redirect to its login page.
- The values are whole addresses, not bare account names, with two exceptions. Instagram stores
  the account name alone, written as it is in the address:
  `https://www.instagram.com/Le_Troquet/?igsh=…` gives `contact:instagram=Le_Troquet`.
  WhatsApp stores the number.
- `LinkProposal.url` is an address a browser can open in every case: for those two, what
  `Links.openUrl` makes of the value (`https://www.instagram.com/NAME`,
  `https://wa.me/DIGITS`).

The keys are the most used ones on taginfo on 2026-12-15: `website` 4 932 380 objects,
`contact:website` 884 547, `contact:facebook` 483 405, `contact:instagram` 320 441,
`contact:twitter` 96 295, `contact:youtube` 81 640, `website:menu` 43 947,
`contact:linkedin` 36 301, `contact:telegram` 23 836, `contact:whatsapp` 20 578,
`contact:tiktok` 17 547.

**Which key** (`Links.keyFor`). The key in the "Key" column, unless the object has the other
key and not that one: an object tagged `contact:website` gets its website there and does not
end up with both.

**Website or menu.** A link that is no profile can always be stored as the website. It can
also be stored as the menu when the object's main key is `amenity` (with or without a lifecycle
prefix) with one of the values `restaurant`, `fast_food`, `cafe`, `food_court`, `bar`, `pub`,
`biergarten`, `ice_cream`. `website:menu` is the key the OSM wiki documents for "the link to
the official menu for a restaurant or similar". Where both are possible, "Menu" is pre-selected
when one of the addresses from the stored one onward has, in lower case, a path that ends in
`.pdf`, or `menu`, `carte`, `karte`, `carta` or `cardapio` anywhere in host or path. Otherwise
"Website" is.

### Adding the link

The dialog "Add this link?" shows, under a QR icon – a clipboard icon for a pasted link:

1. the value that would be stored, monospaced: for an Instagram profile the account name, not
   an address;
2. "Open in the browser", to look before adding;
3. only when the code held a forwarder: in small type "The QR code holds qr.example/x9, which
   only forwards to this address." and "Use the link in the code instead", which replaces the
   proposal by one made from the scanned address alone. For a pasted link the two read "You
   pasted qr.example/x9, which only forwards to this address." and "Use the pasted link
   instead";
4. the kind. With two possibilities: "Add it as" and the radio rows "Website" and "Menu", each
   with its key at the right in small monospaced type. With one: "Added as Instagram" and the
   key under it;
5. a note when there is one: "This link is too long for OpenStreetMap: a tag holds 255
   characters at most." / "The POI already has this link." / "This replaces bistro.example."
   (the value the key has now). Values are compared as text: a POI that holds
   `https://www.instagram.com/bistro` and gets the code of that profile scanned is offered
   "This replaces instagram.com/bistro.", which turns the address into the name;
6. "Cancel", and "Add" – labelled "Replace" when the key holds another value, disabled when the
   link is too long or already there.

"Add" writes the value into the editor's tags (`Links.apply`). As everywhere in the editor,
nothing is stored until Save; the button at the bottom changes from "Still there ✓" to "Save".
After a scan started from the preview, "Add" stores the link itself: see
[From the preview](#from-the-preview).

The steps are the `ScanState` of `ui/EditorSession.kt`: `Camera` → `Checking(url)` →
`Found(proposal)`, or `NoLink(text)` with no text for a Wi-Fi code; no state when no scan is
going on. The check runs in the view model (`MainViewModel.qrScanned`), and its result is used
only if the state is still the same `Checking` – the user may have skipped or cancelled.

A pasted link has no camera step: `MainViewModel.linkPasted(text)` puts the state at
`Checking`, or at `NothingToPaste` when `Links.pasted` finds no address, which is the dialog
"No link to paste". `Checking` and `Found` carry a `LinkSource`, `QR_CODE` or `CLIPBOARD`,
through "Skip" and "Use the … link instead"; it picks the icon and the two sentences about a
forwarder, nothing else.

### From the preview

The "QR" button in the [preview](#main-screen) of the selected POI runs the same scan for that
POI while its editor stays closed: the scanner over the whole screen, "Checking the link" with
"Skip", then "Add this link?", or "No link in this QR code" with "Scan again" – the same
screens with the same words, decided by the same rules. It is for the commonest case on the
street: a code on the door, and nothing else to change. What differs:

- **"Add" – or "Replace" – stores the link at once**, as a pending edit: there is no form with
  a "Save" under it. Like "Save" in the editor it stamps the check date (`CheckDate.saved`), so
  the preview's first button turns to "Checked", the pencil appears beside the type, the disc
  in the pin turns green and the upload button counts the POI.
- **A message says so**, because the preview does not show links: "Website added to Crêperie
  Elo" – the kind as the dialog names it, then the POI's name, or its type when it has none –
  and "Website of Crêperie Elo replaced" when the button said "Replace". When storing has
  something to say about another person's change
  ([When somebody else changes the same POI](#when-somebody-else-changes-the-same-poi)), that
  is said in its place.
- The link is added to the POI as it was when "QR" was tapped, pending changes included: a
  code scanned a minute ago is answered with "The POI already has this link.", and a second
  code can be added as the menu beside the first as the website. A pending move stays.
- Whatever else ends the scan – the cross or back in the scanner, "Cancel", "Close", a tap
  beside a dialog – stores nothing. The POI stays selected and its preview is there again.
- The button is disabled while an upload runs, like the rest of the preview. For a POI with an
  open conflict it asks [the question](#the-question) and does not scan; "QR" is tapped again
  after the answer.
- "Paste link" is not offered here, only in the editor. Seeing and removing the links is the
  editor's part as well: a tap on the preview opens it, and its section lists them.

In the code the scan needs something to hold its `ScanState` and the tags the proposal is made
for. In the editor that is the `EditorSession`; for the preview `MainViewModel.startQrScan(key)`
makes an `EditorSession` of the POI that is never shown (`previewScan`) and that carries
nothing but the scan. `qrScanned` and `skipLinkCheck` work on it when there is one, otherwise
on the open editor. `PreviewScanHost` in `MainActivity.kt` draws `QrScannerScreen` and
`ScanDialogs` for it; `addScannedLink(choice)` stores (`Links.apply` on the POI's tags, then
`Repository.saveTags` without a position) and `endPreviewScan()` drops it. While it is there the
[invitation](#the-invitation) to the survey does not come up. On iOS: one scan flow with two
endings, "put it into the form" and "store it now".

### Opening a stored value

Older data often holds only an account name under the social-network keys.
`Links.openUrl(kind, value)` gives the address a tap on a row opens, tried in this order:

1. a value that starts with `http://` or `https://`: the value itself;
2. WhatsApp: `https://wa.me/` and the digits of the value, when there are at least 7;
3. an account name (letters, digits, `.`, `_`, `-`, with or without `@` in front) for Facebook
   `https://www.facebook.com/NAME`, Instagram `https://www.instagram.com/NAME`, X
   `https://x.com/NAME`, TikTok `https://www.tiktok.com/@NAME`, Telegram `https://t.me/NAME`.
   This comes before the next case because `le.bistro` is a valid Instagram name;
4. a domain with or without a path: `https://` and the value.

Anything else cannot be opened, and the row does not react to a tap.

## Name suggestions

Typing in the name field lists matching brands; picking one sets the brand's tags. The app uses the
current name-suggestion-index (NSI) data, filters it by where the POI is, and asks before
overwriting.

### Bundled data

Two generated text files that the app carries as assets, `nsi.jsonl` and `regions.jsonl`, both
JSON Lines (one JSON object per line, the first line a header). They are not under version
control: the build makes them from the name-suggestion-index of the day, see
[Where the data comes from](#where-the-data-comes-from).

**`nsi.jsonl`** (29 592 entries, 6.4 MB, on 2026-12-15). Header:
`{"format":1, "nsiVersion":…, "commit":…, "generated":…, "matchGroups":{…}}`. `nsiVersion` is
the version in NSI's `package.json`, which is that of its last release; `commit` is the commit
the data was taken from (absent when it was built from a folder); `generated` is the day of the
conversion. The app reads `matchGroups` only – the rest is there to see what an APK contains.
Then one line per entry:

| Field | Meaning |
|---|---|
| `n` | Name to display |
| `k`, `v` | The category the entry is filed under, e.g. `amenity` / `fast_food` |
| `t` | The tags the entry sets |
| `i` | Where it applies: a list of location codes and/or `[lon, lat]` or `[lon, lat, radiusKm]` points |
| `x` | Where it does not apply, same format (optional) |
| `m` | Extra names to match on, from NSI's `matchNames` (optional) |
| `p` | Regular expressions of keys whose existing value must be kept, from NSI's `preserveTags` (optional) |
| `o` | Present (value 1) when the entry comes from NSI's "operators" tree rather than "brands" |

What the script includes: the trees `brands` and `operators`, and the keys `amenity, shop,
craft, tourism, club, office, healthcare, leisure, emergency, attraction`. NSI's *templates*
(for example "every bank is also an ATM brand") are expanded the way NSI's own
`lib/file_tree.ts` does it. A template may pick the entries it copies by patterns on their `id`
(`templateInclude`, `templateExclude`). An entry somebody has just added has no `id` yet – NSI's
own build writes it later – and counts as matching no pattern: left out where a template names
what to include, copied where it names what to exclude. `matchGroups` is copied from NSI's
`config/matchGroups.json`: groups of categories that count as the same kind of place, such as
bar / pub / restaurant.

**`regions.jsonl`** (854 regions, 1.3 MB). Header
`{"format":1, "nsiVersion":…, "commit":…, "generated":…}`.
Then one line per region:

| Field | Meaning |
|---|---|
| `ids` | Every location code that is true inside this region, lower case: for England `001` (world), `150` (Europe), `gb`, `gb-eng`, and the Wikidata id |
| `cc` | ISO country code, lower case (optional) |
| `name` | For humans (optional) |
| `b` | Bounding box `[west, south, east, north]` |
| `g` | The outline: polygons separated by `\|`, rings by `/` (outer ring first, then holes), each ring `lon lat lon lat …` with 5 decimals |

A region is either one country-coder border feature or one of NSI's own areas
(`features/**/*.geojson`, referred to by entries as e.g. `fr-idf.geojson`). Groups such as
"Europe" have no outline of their own; they exist through the `ids` of their member regions.

Both files are plain text deliberately: the Android build silently unpacks assets ending in
`.gz` and renames them, and the APK compresses assets anyway.

### Where the data comes from

The app always ships the name-suggestion-index as it was on GitHub when the APK was built.
Three tasks in `app/build.gradle.kts` see to it; they run in every build that packages the app
or runs the unit tests, before the assets are merged.

| Task | What it does |
|---|---|
| `fetchNsi` | Keeps `tools/cache/name-suggestion-index-main.zip` equal to `https://github.com/osmlab/name-suggestion-index/archive/refs/heads/main.zip` (11 MB) |
| `fetchBorders` | Keeps `tools/cache/borders.json` equal to `https://raw.githubusercontent.com/rapideditor/country-coder/main/src/data/borders.json` (0.6 MB): the country borders NSI resolves its location codes with |
| `generateNsi` | Runs `python3 tools/build_nsi.py --nsi <zip> --borders <file> --out app/build/generated/assets/generateNsi`, and only when the zip, the borders or the script have changed since the last run. The folder is registered as an asset folder of every build variant |

**Downloading (the two fetch tasks).** They run every time, but download only what has changed:

- The request carries `If-None-Match` with the `ETag` the server sent with the previous
  download (kept beside the file, in `<file>.etag`). GitHub answers `304 Not Modified` to an
  unchanged branch, which takes about 0.3 s; a build with nothing new takes no longer than
  that. NSI's main branch changes several times a day, so the first build of a day usually
  downloads (about a second) and converts (half a second).
- A download goes into `<file>.part`, is checked (a zip must open and have entries, the JSON
  must end with `}`) and only then replaces the previous file. Without the check a download cut
  short would stay, because the server would then report "not modified" for it.
- When the server cannot be reached or answers with an error, the build prints a warning and
  goes on with the file of an earlier build. Only when there is no earlier file does the build
  fail.
- Gradle's offline mode (`--offline`, or the switch in Android Studio) sends no request at all.
- Timeouts: 10 s to connect, 30 s without data. User-Agent `nsi-asset-builder`.
- `tools/cache/` is ignored by Git and survives `./gradlew clean`. Deleting it makes the next
  build download everything again.

**Converting (`tools/build_nsi.py`).** The script reads NSI's *source* files (`data/`,
`features/`, `config/matchGroups.json`, `package.json`), so NSI does not have to be built, and
reads them straight from the zip without unpacking it. GitHub puts everything in one top
folder and stores the commit id as the comment of the zip; that is where the header's `commit`
comes from. Only the Python standard library is used. The script refuses to write anything
when fewer than 15 000 entries or 400 regions come out: that would mean the layout of NSI has
changed, and a build that fails is better than an app without brands. Its two files are
written beside the old ones and renamed at the end, so a failed run leaves the previous
result alone.

It can be run by hand, to look at the result or to try a change of the script:

```sh
python3 tools/build_nsi.py --nsi tools/cache/name-suggestion-index-main.zip --out /tmp/nsi
python3 tools/build_nsi.py --nsi ~/p/name-suggestion-index --out /tmp/nsi   # a checkout works too
```

(Without `--borders FILE` it uses `tools/cache/borders.json`, downloading it if it is missing.)

**When the current data cannot be converted.** The build always takes the tip of a branch that
other people change, so one day the script may not understand it. The build then fails at
`generateNsi` with the script's message. To go on working until the script is adapted, build
from a fixed copy – an older checkout, or the zip of a release such as
`https://github.com/osmlab/name-suggestion-index/archive/refs/tags/v9.0.20261210.zip`:

```properties
# local.properties (or -Pnsi.source=… on the command line)
nsi.source=~/p/name-suggestion-index
```

With `nsi.source` set, `fetchNsi` does not run and nothing is downloaded from
name-suggestion-index; the borders still are. The same line is the way to try an edit to NSI in
the app before proposing it upstream, and to make a build that can be repeated exactly.

**Python.** The task starts `python3` from the `PATH` of the Gradle daemon, which under Android
Studio can be shorter than the one of a terminal. `nsi.python` names another one. If it cannot
be started the build fails with a sentence that says so.

### Which entries apply here

`RegionIndex.codesAt(lat, lon)` returns the union of `ids` of every region that contains the
position (bounding box first, then even-odd ray casting on the outline, holes excluded). `001`
is always included.

`NsiIndex.load` then keeps an entry when

- at least one item of `i` matches: a code that is among the codes here, or a point within its
  radius (25 km when none is given – NSI's default);
- no item of `x` matches;
- its tags describe a POI by this app's own rules.

Anywhere in the world this leaves a small fraction of the entries. The index is kept in memory
and rebuilt when the set of codes changes or the position is more than 5 km from where it was
built. It is loaded in the background when an editor opens, for the POI's position; until it is
ready there are simply no suggestions.

### Matching what is typed

Both the query and the names are *simplified* first (`NsiText.simplify`): `&` becomes "and",
accents are removed (Unicode NFD, combining marks dropped), everything that is not a letter or
digit is dropped, the rest is lower-cased, and `ß æ œ ø đ ł ı` become `ss ae oe o d l i`.
"Crédit Agricole" → `creditagricole`.

Each entry is searched under: its display name, the values of its `name`, `brand`, `operator`,
`short_name`, `alt_name`, `official_name` tags including language variants (but not
`…:wikidata` / `…:wikipedia`), and its `m` names. For every such name there is also a set of
*word tails*: the name from its second word on, from its third word on, … (up to 8 words; words
are split at spaces and `- _ / . , : ; ' ’ ( ) & +`), so that "agricole" finds "Crédit Agricole".

A query needs at least 2 characters after simplifying. An entry matches when a name or a word
tail starts with the query. At most 8 results, ordered by:

1. same kind of place as the edited object first – the entry's category, or one in the same
   match group, equals one of the object's `key/value` tags (lifecycle prefixes ignored);
2. exact name, then name starting with the query, then word tail starting with the query;
3. brands before operators;
4. shorter matched name first;
5. alphabetically.

Each suggestion is shown as the name, and below it the type and the main tags it would set.

### Applying a suggestion

`NsiApply.apply(currentTags, originalName, entry)`:

1. The `name` typed so far was only a search text: it is replaced by the name the object had
   before typing started (or removed if it had none). The entry's own `name`, if it has one, is
   then set in step 4.
2. `brand` and `brand:*` tags that the entry does not set are leftovers of the previous brand
   and are removed.
3. If the entry is filed under a different key than the object's main key, and the object does
   not carry the entry's key, the old main tag is removed (a `shop` that became a restaurant),
   and with it what only completes it (`healthcare=pharmacy`), as in
   [Changing the kind of place](#changing-the-kind-of-place). With the same key but another value
   only the latter goes here; the main tag itself is replaced in step 4.
   This is only done when the old main key is one of the first-row POI keys.
4. Every tag of the entry is set – except keys matching one of the entry's `p` patterns when
   the object already has a value for them.
5. Special case: for `amenity=atm`, `vending_machine` and `payment_terminal`, when the entry's
   `name` equals its `brand`, the entry's `name` and `name:*` are not applied. The machine is
   not called like the bank; the object keeps its own name, if any.

If applying would replace or remove a value the object already has (the name aside), the app
first asks: "Use “Five Guys”?" with the list `cuisine: crepe → burger`, and Cancel / Replace.
If nothing is overwritten, the tags are applied immediately. Nothing is saved until the user
presses Save.

### A brand the tags do not name

A shop is often mapped with the name on its sign and nothing else: `name=APC`, no `brand`, no
`brand:wikidata`. When the editor is open on such a POI it says so and offers the missing
tags. iD does the same in its validator; here the user is standing in front of the shop, which
is the right moment to ask. The same box appears when the tags do name a brand, but another one
than the name stands for; replacing that takes a confirmation.

**Recognising it** – `NsiIndex.match(tags)` returns an entry only when all of this holds:

1. The object is open (its main key has no lifecycle prefix: the brand has left a
   `disused:shop`).
2. The entry is filed under the object's kind of place (`shop/clothes`), or under one in the
   same match group (bar / pub / restaurant). If entries of the exact kind fit, only those
   are considered. Exception: `shop=organic` is deprecated in OpenStreetMap (the recommended
   tagging is the store type plus `organic=only`), so an object with it fits any `shop` entry
   whose tags have `organic=only` or `organic=yes` – in practice organic supermarket and
   convenience chains such as Bio C' Bon. For such a match the box also lists
   `shop: organic → <the entry's value>`, and accepting replaces it; this is the only case
   where the box changes the kind of place. `shop=health_food` (supplements, vitamins) is
   another kind of place and is not matched with supermarkets.
3. The object's `name` equals one of the names the entry is searched under (see
   [Matching what is typed](#matching-what-is-typed)), both simplified – so case, accents,
   spaces and punctuation do not matter, but it must be the whole name: no prefix, no word
   tail, no "one letter off". Only if `name` leads nowhere is `brand` tried, and then
   `operator` (a cash machine has no name but says `operator=…`).
4. The entry has an id: `brand:wikidata`, or `operator:wikidata` when it has no
   `brand:wikidata`. About one entry in ten has neither and is never suggested.
5. The object does not carry that id already. More precisely: if the id tag of *any* entry
   fitting rules 2–4 holds that entry's id (alone or in a `;`-separated list), the object is
   settled and nothing is offered – also when two brands share the name and it names the
   other one. An object that has the id tag with a value none of them has is still matched,
   as a **replacement**: name and id contradict each other, and the user is asked which is
   wrong (see "Replacing a brand" below).
6. The object does not rule the entry out: `not:brand:wikidata` (or `not:operator:wikidata`),
   a `;`-separated list, does not contain the entry's id.
7. If several entries fit, they all have the same id. Two brands of one name are not guessed
   between. (Of several entries with the same id the first is taken: brands before operators,
   then by display name.)

Deliberately absent: any guess at typing mistakes. A count over 3400 POIs in central Paris
found six names one letter away from a brand of their kind; three were real mistakes ("Alain
Affelou"), three were other businesses ("Marlette" is not "Mariette"). Renaming an independent
café after a chain is worse than leaving a typo. The same count found 8 POIs this section
applies to, next to 342 that name their brand already; expect more where fewer mappers have
been.

**What is offered** – `NsiApply.changes(tags, entry)`, a list of `TagChange(key, before, after)`
(`before` empty for a new tag, `after` empty for a removed one). Unlike a suggestion the user picked
while typing ([Applying a suggestion](#applying-a-suggestion)), this one comes unasked, so it
only completes:

| Tag of the entry | What happens |
|---|---|
| The object does not have it | Added |
| `brand`, `brand:*` – or `operator`, `operator:*` when the entry's id is `operator:wikidata` | Added, or brought in line when the object says something else (`brand: bouygues → Bouygues Telecom`) |
| Any other tag the object already has (`cuisine`, `takeaway`, `opening_hours`, `name:en`, …) | Left as it is |
| A key matching one of the entry's `p` patterns that the object already has | Left as it is, also within the brand's own tags |
| A POI key (`amenity`, `shop`, … – `AMENITY_MAIN_KEYS`) | Never added or changed: a bar that carries a pub chain's name stays a bar |
| `name`, `name:*` | Added only when the object has none; never for a cash machine, vending machine or payment terminal whose entry repeats the brand as name. An existing name is left to the spelling choice below |
| A second identity – `operator` + `operator:wikidata` beside the brand's, or `network…` | Added only if nothing on the object contradicts it. If any tag of that family has another value (`operator=Dupont SARL` on a franchise), the whole family is left out: one company's id beside another company's name would be wrong |

**Replacing a brand.** When the object already has the id tag with another value, that tag is
one of the brand's own and is brought in line like the rest (`brand:wikidata: Q761072 →
Q130240418`). In addition, every other `brand:*` tag of the object that the entry does not set
(`brand:wikipedia`, …; `operator:*` for an operator entry) is removed, unless a `p` pattern
keeps it: it describes the brand the object will no longer claim to be. This is what picking
a brand while typing does too. The match carries the old id (`replacedId`) and, if an entry
valid here has it, that entry's display name (`replacedName`), so the user can be told what
they are about to overwrite: "Carrefour City" is a different statement from an id the list
does not know, which is often just outdated. If the id itself falls under a `p` pattern,
nothing is offered.

**The spelling of the name** is a separate, optional part. When the object's `name` took part
in the match and is not written exactly like the entry's `name` ("APC" / "A.P.C.", "master
poulet" / "Master Poulet", but also "Société Générale" / "SG" after a rebranding), a check box
offers the entry's spelling. It is not ticked: in OpenStreetMap the sign decides, and the user
can see the sign. It is not offered when the object was recognised by its `brand` or
`operator` – a post office called "Bureau de poste du Marais" keeps its name – nor for the
nameless machines above.

**The box** sits directly under the name field, on the secondary container colour (it is a
hint, not a warning). It is hidden while the list of brands for what is being typed is open,
and follows the tags as they are edited: typing a brand's name by hand and leaving the field
makes it appear, accepting or refusing makes it go.

- "Looks like A.P.C." (the entry's display name)
- "A known brand, but the tags do not say so. Missing:" ("operator" for an entry identified by
  `operator:wikidata`). For a replacement: "A known brand, but the tags name another one:
  Carrefour City (Q2940187). Would change:", or, when the list has no entry with the old id,
  "A known brand, but the tags carry another id: Q761072, which is not in the list of brands
  here. Would change:"
- one line per tag in a fixed-width font: `brand=A.P.C.` for a new tag, `brand: apc → A.P.C.`
  for a corrected one, `brand:wikipedia: fr:X → (removed)` for a removed one
- the check box "Also write the name as “A.P.C.”", when there is a spelling to offer
- the buttons "It is another business" and "Add tags" – for a replacement "Replace brand…"
  ("Replace operator…")
- small print: "“It is another business” is noted on the map as not:brand:wikidata=Q546542, so
  that no editor suggests it again."

"Add tags" sets the listed tags, and the name if the box is ticked (`NsiApply.complete`).

"Replace brand…" does the same after one more question, because it overwrites what another
mapper tagged on purpose: a dialog "Replace the brand?" with "The map says this is Carrefour
City (brand:wikidata=Q2940187). Going by the name it is Carrefour." – or "The map has
brand:wikidata=Q761072, which is not in the list of brands here. The list knows Regus as
Q130240418." – then "Replace only if the tags are wrong and not the name. This changes:", the
same lines as in the box (plus `name → …` if the spelling box is ticked), and "Cancel" /
"Replace". "Cancel" leaves the box as it was.

"It
is another business" adds the entry's id to `not:brand:wikidata` (`NsiApply.rejected`): that is
the tag by which OpenStreetMap editors are told to leave a namesake alone, so the refusal
travels with the object instead of being remembered on one phone. On a replacement it is the
answer "the tags are right": the id the object has stays. All of them only change the tags in
the editor; nothing is stored until "Save", and they show up in the upload dialog like any
other edit. Not answering is fine too: the box comes back the next time the POI is opened.

Only the editor shows it. The map and the preview give no hint that a POI has a suggestion.

### A completely different name

When the name of a POI changes from "McDonald's" to "Chez Lila", another business has most likely
moved in, and the opening hours, the website and the Wikidata id on the object are still the old
one's. The editor then offers to remove them. It never removes anything by itself.

**When a name is completely different** – `NameChange.isAnotherName(before, after)`, where
`before` is the name when the editor was opened (pending edits included, so a new name that was
saved earlier is not asked about again). Names are compared simplified, as in
[Matching what is typed](#matching-what-is-typed):

1. If either is empty, the answer is no: a first name is no change of name.
2. Two words are *close* when they are equal, or differ by one letter (Levenshtein distance) when
   the shorter one has 5 letters or more, by two from 9 letters. If the whole names are close,
   the answer is no ("APC" / "A.P.C.").
3. Both names are split into words at spaces and punctuation. Single letters and articles (`le`,
   `de`, `the`, `and`, `der`, … – list `ARTICLES`) are dropped; if nothing is left, the whole name
   counts as one word.
4. Words for the kind of place (`boulangerie`, `restaurant`, `bar`, `hotel`, `credit`, … – list
   `KINDS`, French, English, German, Spanish, Italian) are dropped too. "Boulangerie Martin" /
   "Boulangerie Dupont" is another name.
5. If a name has nothing but such words, it is the same name exactly when all of its words are in
   the other one: "Boulangerie" / "Boulangerie Martin" is the same, "Café Bar" / "Café Martin" is
   not.
6. Otherwise it is another name when no remaining word of one is close to one of the other. So
   "Carrefour" / "Carrefour City" is the same name, and so is any extension or shortening.

Both lists are hand-picked. A kind of place that is missing from `KINDS` only means that the
question is not asked when both names contain it.

One exception, `NsiIndex.isSameBrand`: the new name belongs to an entry of the brand index
whose id the object had, or which the old name also belongs to ("McDo" → "McDonald's").

**Which tags are suspected** – `ObsoleteTags.find(downloaded, current, vouched)`. A key counts
together with everything below it (`brand` includes `brand:wikidata`):

| | Keys |
|---|---|
| Who it is | `brand`, `operator`, `network`, `owner`, `branch`, `wikidata`, `wikipedia`, `not:brand`, `not:operator`, `not:name`, `name:*` (not `name`), `alt_name`, `short_name`, `official_name`, `int_name`, `loc_name`, `ref:vatin`, `ref:FR:SIRET`, `ref:FR:SIREN`, `ref:FR:NAF` |
| How to reach it | `website`, `url`, `contact`, `phone`, `mobile`, `fax`, `email`, and the social networks without `contact:` – but not an address written as `contact:street`, `contact:housenumber`, … |
| When | `opening_hours`, `happy_hours`, `service_times`, `opening_date`, `start_date` (not on an object that is also a `building`: there it is the year of the building) |
| What it is like | `description`, `cuisine`, `diet`, `stars`, `image`, `wikimedia_commons`, `mapillary`, `panoramax` |

Address, level, wheelchair access, toilets, outdoor seating, takeaway, means of payment and
everything else are not offered: they belong to the premises, or the next tenant often shares
them. `old_name`, `note` and `source` stay as well. The idea, and which keys belong to a business,
is close to what StreetComplete removes when a place is replaced (`ReplacePlaceUtils.kt`); its
list is much longer, and it removes without showing the tags.

Of these keys, a tag is offered only if

- its value is still the downloaded one – what the user has changed or added is up to date; a
  POI the user added therefore never gets the question;
- the brand the user picked or confirmed in this editor does not say the same (`cuisine=burger`
  stays when one burger chain follows another).

**The box** is under the name field, after the brand box, on the same colour. While the name
field has the focus it is hidden, because a half-typed name is always a different one. "New name,
new business?", then "“McDonald's” became “Chez Lila”. These tags are from before and probably no
longer true. Remove:", one row with a check box per tag (`opening_hours=…`, at most two lines),
all ticked, and the buttons "Keep all" and "Remove 9 tags" (the number of ticked ones; disabled at
none). Both only change the editor, and the question is not asked again until the editor is
closed. The list follows the tags: entering new opening hours takes the old ones off it.

**At "Save"** an unanswered question comes up as a dialog with the same text, rows and buttons;
this is what a user sees who types a name and saves at once. Either button then saves. Back or a
tap outside returns to the editor without saving.

A per-tag check date goes with its tag ([Check dates](#check-dates)).

### A name read in capitals

Shop signs are often lettered in capitals. The AI scanner then reads `PHARMACIE DE L'EGLISE`,
and the map wants "Pharmacie de l’Église". Capitals on a sign are a matter of lettering, not of
spelling, so the name of a scan is rewritten before the review shows it:
`SignName.fromCapitals(name, country, brand)`, called from `MainViewModel.onAiPhotoCaptured` with
the country and the brand index of the POI's position, whichever of the three methods read the
photo. The prompts are unchanged: the models still copy the name as it is printed, and the rule
is the same for all of them.

It runs once, on what was read. What the user leaves or types in the "Name" field of the review
is stored as it stands, capitals included.

**When** – only when the name has at least one capital letter and no small one
(`SignName.isAllCapitals`). A single small letter (`McDONALD'S`, `BOULANGERIE Martin`) means
that somebody chose the capitals, and the name is left alone. A name in a script without
capitals never qualifies.

**A known brand first** – `IKEA`, `KFC` and `LIDL` cannot be told apart by rule; the brand index
knows that they are IKEA, KFC and Lidl. `NsiIndex.spelling(name)`, on the index for the POI's
position ([Which entries apply here](#which-entries-apply-here)):

1. The whole name, simplified as in [Matching what is typed](#matching-what-is-typed), must be
   one of the names an entry is searched under. The candidates are the values of those entries'
   name tags (`name`, `brand`, `operator`, `short_name`, `alt_name`, `official_name`, with their
   language variants) that simplify to the same.
2. If exactly one candidate differs from the name as read only by what capitals change – the
   case, the accents, and the form of the apostrophe (`NsiText.unaccented`: Unicode NFD,
   combining marks dropped, `’` as `'`, lower case; spaces and punctuation stay) – it is the
   answer: `LIDL` → Lidl, `IKEA` → IKEA, `CREDIT AGRICOLE` → Crédit Agricole, `MCDONALD'S` →
   McDonald's, `GIFI` → GiFi.
3. Otherwise, if one of the candidates is itself in capitals (`A.P.C.` for `APC`, or two brands
   written "Aldo" and "ALDO"), the name stays as it was read: an acronym must not become a word,
   and the rest is for the [brand box](#a-brand-the-tags-do-not-name) to offer.
4. Otherwise the index has no say and the rules below apply. That is the case for a name it does
   not know, knows only as an extra name to match on (`SOCIETE GENERALE` in France, where its
   entry for the bank is named "SG"), or writes with other spaces and punctuation (`GRAND
   OPTICAL` for "GrandOptical").

The kind of place is not looked at: a brand is written the same on whatever carries its name.
The index's answer is used exactly as it is, apostrophe included.

**Otherwise, word by word.** A word is a run of letters and digits together with the apostrophes
(`'` or `’`) inside it: `L'EGLISE` is one word. Whatever stands between the words – spaces,
hyphens, `&`, dots, quotation marks – is copied. For each word, the first rule that fits:

| | Rule | Examples |
|---|---|---|
| 1 | A word with a digit stays as it was read | `24H`, `3M` |
| 2 | Two or more Latin capitals A–Z without a vowel (A E I O U Y) stay, and so do two or more of I, V, X. Not the abbreviations `st dr mr mrs jr ltd` | `KFC`, `SNCF`, `BNP Paribas`, `Henri-IV`, `Louis XVI`; but `St Mary's` |
| 3 | A link word is small, except as the first word of the name. The list (`LINKS`): `de du des au aux à et en sur sous pour par dans avec sans`, `of and at in on for by to with from the an`, `del y con por para`, `di da della dello dei degli delle alla alle per`, `do dos das em`, `und am im zum zur von vom bei für mit`, `op` – and the single letters `a à y e`, which count only when another word follows after spaces or one hyphen, and (unless first) the same stands before | `Café de la Paix`, `Fish and Chips`, `Hotel am See`, `Once Upon a Time`; but `A.P.C.`, `H&M`, `Vitamine A` |
| 4 | An article – `le la les un une el los las il lo gli der die den dem het een` – is small only directly after a link word or after `chez`. Anywhere else it begins the name proper and gets its capital | `Hôtel de la Gare`, `Chez la Mère Catherine`; but `Tabac Le Balto`, `Pizzeria Il Forno` |
| 5 | Any other word: a capital, then small letters | `Boulangerie Martin`, `Аптека` |

A word with an apostrophe is split at it. The part before follows the rules above, with
`d dell all nell sull dall` as link words and `l` as an article. After one of those, and after
`o`, the next part gets a capital, provided it has more than one letter: `d'Or`, `Chez l'Ami`,
`Restaurant L'Atelier`, `dell'Orso`, `O'Neill`. Every other part after an apostrophe is small:
`C'est`, `Joe's`, `All's`, `Aujourd'hui`.

`van` and `al` are left out of the link words on purpose: they begin as many proper names ("Van
Dijk", "Al Diwan") as they link words. Small and capital letters are Unicode's, without a
language – except in Turkey and Azerbaijan (country `tr`, `az`), where `I` goes with `ı` and `İ`
with `i`: `IŞIK` → Işık.

**In France** – country `fr`, which the region index also gives for the overseas territories,
and `mc` (`Repository.countryAt`) – three things more:

- An apostrophe inside a word becomes the typographic one, `’`. Elsewhere it stays the character
  that was read.
- Accents come back. Capitals usually drop them, and a word that equals one of the 396 words of
  `SignName.FRENCH` without its accents (`œ` counted as `oe`) is written like that word: `EGLISE`
  → Église, `CAFE` → Café, `HOTEL` → Hôtel, `PATISSERIE` → Pâtisserie, `FRERES` → Frères,
  `GENEVIEVE` → Geneviève. The list is hand-picked – kinds of place, trades, what shops call
  themselves, first names – and holds only words whose bare form is not another word a name is
  likely to contain: no `côte` (cote, côté), `pâte` (pâté), `prés` (près), `très` (the Spanish
  three), `comté` (comte). A word that carries its accents on the sign simply keeps them.
- A lone `A` that fits the condition of rule 3 is the preposition: `à`, or `À` as the first word
  (`A LA BONNE HEURE` → À la Bonne Heure, `PRET-A-PORTER` → Prêt-à-Porter). And `THE` directly
  after `de`, `du` or `au` is tea: `SALON DE THE` → Salon de Thé.

Outside France none of the three is done: `HOTEL`, `CINEMA` and `CAFE` are other languages' words
too, and the typographic apostrophe is a French habit on the map. So `PHARMACIE DE L'EGLISE`
gives "Pharmacie de l'Eglise" in Brussels.

**Limits**, all of them left to the review, where the name is an ordinary text field (and where,
with the method "OCR + AI parsing", "Show OCR text" shows what was read):

- An acronym with a vowel becomes a word unless the index knows it as a whole name: `RATP` →
  Ratp, `BANQUE CIC` → Banque Cic (but `CIC` alone stays).
- Accents come back only in France and only for the listed words. Other languages get the
  capitalisation and nothing else; French names in Belgium, Switzerland or Canada too.
- Whether an article begins the name proper cannot be known: `C'EST LA VIE` → C’est La Vie.
- A name that is only partly in capitals is not touched.

`SignNameTest` holds an example of every rule. A trial with some 140 names of chains and shops
seen in Paris, against the brand files of 2026-12-22, went wrong where the limits say it does:
acronyms the index does not have (`RATP`, `PMU`), an accent in a word that is not listed
(`L'OREAL` → L’Oreal), and a brand that mixes its capitals when the index has no entry for it
here (`TEDI` → Tedi, for "TEDi").

## OpenStreetMap data
## OpenStreetMap data

All requests go to the API base of the configured server: `https://api.openstreetmap.org`, or
`https://master.apis.dev.openstreetmap.org` with `osm.server=dev`. Every request carries the
header `User-Agent: StillThere/<version> (Android POI survey app)`. `data/OsmApi.kt` is the
client.

### Download

`GET /api/0.6/map?bbox=west,south,east,north` (coordinates with 7 decimals), no login needed.
The box reaches 500 m from the list centre in each direction. The XML answer is parsed as a
stream:

- only objects that are POIs by the rules above, or that carry a house number
  ([House numbers](#house-numbers)), are kept;
- a node's position is its own; a way's is the centre of the bounding box of its nodes; a
  relation's is the centre of the bounding box of those members whose position is known. An
  object with no known position is dropped;
- ways keep their node ids and relations their members, because an upload has to send them back;
- an object that a way or a relation in the answer refers to is flagged as a member, which
  decides later whether it may be deleted (see [Removing a POI](#removing-a-poi)).

If the API answers 400 with "too many nodes", the box is split into four quarters, each fetched
on its own, down to three levels; duplicates from neighbouring quarters are removed.

Storing a download replaces everything previously stored inside the box, so objects deleted on
the server disappear – except objects that have a pending edit, which are never removed. The box
is recorded with its download time, and older recorded boxes lying completely inside it are
forgotten. Finally, every pending edit is put onto the version that came
([When somebody else changes the same POI](#when-somebody-else-changes-the-same-poi)): pending
changes that the fresh data already contains are dropped, and so is
a pending removal of an object whose version is no longer the one the user removed. A pending
move is dropped when the fresh object is already at that position, or has turned out to be part
of a way or relation; otherwise it stays, like the tag changes, whoever else moved the node in
the meantime. An object with a pending edit that should have been in the box and was not – it was
deleted, moved away, or is no POI any more – is afterwards compared with the server on its own.
A POI the user added is not touched by a download: it is not in the answer, and it
is kept because it has a pending edit.

The old data is removed only once the new data has arrived, in one database transaction. An
update that fails, for lack of a connection for example, therefore leaves everything as it was.
Only the box is replaced: POIs stored for other places stay.

A position is **covered** when the box of 100 m around it lies inside one recorded box. Covered
by a box younger than 3 days: nothing shown. Covered only by older ones: it is fetched again, or
"downloaded more than 3 days ago" is shown. Not covered: "No data for this area".

**When a download starts.** By the user: a tap on the update button (there while no changes wait
for upload, whatever the age of the data), on the status line, or on "Download this area" in the
panel of the placing mode. By the app: every time the list is rebuilt for a list centre that is
**not covered, or only by a box older than 3 days** – the device has moved, the user has let go of the map, the editor has closed – as long as all of the following holds
(`core/osm/AutoDownload.kt`):

| Condition | Why |
|---|---|
| No download or upload is running | |
| No POI is open in the editor | Stored data is not replaced under an open editor; the download follows when it closes |
| While the map follows the device: the device's position is known | Before the first fix the map only shows where the app was used last |
| While the user moves the map by hand: zoom 15 or closer (`MIN_ZOOM = 15.0`) | Further out the user is finding their way, and every time the finger lets go would be a request. A phone shows about 1.5 km at zoom 15, a little more than one download |
| The list centre is 200 m or more (`HOLD_RADIUS_M = 200.0`) from the *hold*, if there is one | See below |

The **hold** is one position, kept in memory only: the list centre of the last download that
failed, or the one at which the user chose "Remove downloaded data". Without it a phone with no
connection would ask again every 5 m of walking, and removed data would be back the next
moment. A download that succeeds lifts it, whoever started it; one that fails moves it there.
The app does not ask again by itself when the connection returns.

Wherever the app does not download, the status line and the button are there for the user.

Data that is merely old goes on being usable. When renewing it by itself fails, the app therefore
says nothing – without a connection that would be a message every 200 m – and the yellow line
stays. A failure where there was no data, or after a tap, is reported.

While an upload runs the editor cannot be opened (`MainViewModel.openEditor`): the upload may be
about to give a POI the user added its real id. While a download runs it can. The download may
then replace the POI under the open editor; saving does not compare with the stored version but
with the one the editor was opened on, and puts the difference onto the stored one. What
somebody else has changed in between is therefore not undone.

"Downloading…" is set in the same state update that records "not covered", so the red line
does not flash up before the spinner. The outcome is reported as for a download by hand
("1721 POIs downloaded", "Download failed: no internet connection").

### House numbers

The map writes the house numbers of the area ([Map](#map)). They come from the same download
as the POIs (`core/osm/HouseNumber.kt`), not from the tiles of the street map. OpenMapTiles
keeps one address per street and number in a tile, and where the addresses do not name their
street – in Paris they are nodes with nothing but `addr:housenumber`, the street being named by
a relation – that is one of each number per tile of 1.6 km. Around the café the user reported
(2026-12-28, node 14112620479, Avenue de la Bourdonnais) OpenStreetMap had 93 addresses within
120 m and the tile 9.

- **Which objects.** Every node, way and relation of the download with the tag
  `addr:housenumber` and a position – a node's own, the middle of a building: the rules of
  [Download](#download) – **except POIs**. A POI's number would stand under its marker, where
  nothing is written, and the building it is in mostly has the number too.
- **What is written** (`HouseNumbers.text`): the value, without spaces around it. A list –
  values separated by `;` or `,` – is written as its first and last with an en dash between
  them (`1;3;5` → `1–5`). A text of more than 10 characters is cut to its first 9, without a
  space at the end, and "…". An empty value gives nothing.
- **Every address once** (`HouseNumbers.of`). Where addresses name their street, the same one
  is often on several objects: the door, the building, a ticket machine in front of it. In
  Berlin Mitte 112 of the 1267 numbers of a download were such repeats. Objects with the same
  written number and the same street (`addr:street`, or `addr:place` without one) that are no
  more than 50 m apart (`SAME_ADDRESS_M`) are one address. It is written on the object most
  likely to be the door: the one with the fewest tags that do not begin with `addr:`, then a
  node before a way before a relation, then the lowest id. The objects are gone through in
  that order, and one is dropped when it is within 50 m of one already kept. Objects that do
  not name their street are never taken for the same address: at a corner two streets can have
  the same number a few metres apart.
- **Stored** in the table `housenumber` ([Storage](#storage)) under the key of the object, with
  its position and the text as written. A download replaces the numbers inside its box like
  the POIs, in the same transaction; "Remove downloaded data" removes them all. An object
  whose middle lies outside the box – a building on its edge – comes with every download of
  the box and replaces itself, which is what the key is for.
- **Read** for the map together with the markers and for the same area – the part of the map
  in view and half as much again on each side – but only from zoom 16
  (`HOUSE_NUMBERS_READ_ZOOM`), half a level before the map writes them; further out the map is
  given none. At most 3000 (`MAX_HOUSE_NUMBERS`), with more the ones nearest to the middle of
  the view, in the order of their keys. They are read again when the map shows something the
  last reading did not hold (`numbered` in `MainViewModel`, the counterpart of `listed`), and
  whenever stored data changes.

There are numbers only where data has been downloaded, and only where OpenStreetMap has them
on nodes, buildings or other objects that are not POIs. Not used: ways with
`addr:interpolation` (the numbers between two ends), `addr:housename`, `addr:unit`, and an
address that only a POI carries.

### Storage

SQLite database `stillthere.db`, schema version 5 (`data/PoiStore.kt`):

```sql
CREATE TABLE poi (
  key TEXT PRIMARY KEY NOT NULL,   -- n123 / w123 / r123; n-1, n-2 ... for a node the user added
  version INTEGER NOT NULL,        -- 0 for a node the user added
  lat REAL NOT NULL, lon REAL NOT NULL,
  tags TEXT NOT NULL,              -- JSON object
  nodes TEXT NOT NULL DEFAULT '',  -- way: node ids, comma-separated
  members TEXT NOT NULL DEFAULT '',-- relation: JSON array of members
  timestamp TEXT,                  -- last edit on the server, ISO 8601
  downloaded INTEGER NOT NULL,     -- ms since epoch
  member INTEGER NOT NULL DEFAULT 0); -- 1 when a way or relation refers to the object
CREATE INDEX poi_lat ON poi (lat);
CREATE TABLE area (west REAL NOT NULL, south REAL NOT NULL, east REAL NOT NULL, north REAL NOT NULL,
                   downloaded INTEGER NOT NULL);
CREATE TABLE edit (
  key TEXT PRIMARY KEY NOT NULL,
  changes TEXT NOT NULL,           -- JSON object: key -> new value, or null to remove the key
  updated INTEGER NOT NULL,
  error TEXT,                      -- why the last upload of this edit was refused
  deleted INTEGER NOT NULL DEFAULT 0, -- 1 when the user asked for the object to be removed
  lat REAL, lon REAL,              -- where the user moved the object to; NULL when it was not moved
  base TEXT);                      -- JSON object: the server's tags the changes were made on
CREATE TABLE housenumber (
  key TEXT PRIMARY KEY NOT NULL,   -- the object that carries the number: n123 / w123 / r123
  lat REAL NOT NULL, lon REAL NOT NULL,
  number TEXT NOT NULL);           -- as it is written on the map
CREATE INDEX housenumber_lat ON housenumber (lat);
```

**A node the user added** is a `poi` row with a key of its own, version 0 and no tags (`{}`),
plus an `edit` row that holds all its tags as changes. Its id is the lowest id in use among such
rows minus one, starting at −1 (`PoiStore.nextNewId`); ids become free again after an upload,
which does no harm because nothing else refers to them. The row always has its edit row, and
that is what keeps it when an area is downloaded again or the downloaded data is removed. If
saving leaves such a node without a single tag, both rows are deleted.

**Reading the POIs of a box** finds an object by where the server has it *or* by where the user
moved it: `… WHERE (p.lat/p.lon inside the box) OR p.key IN (SELECT key FROM edit WHERE lat/lon
inside the box)`. The caller then measures from `Poi.position`.

Version 4 lacked the table `housenumber` ([House numbers](#house-numbers)). A version-4
database gets it empty, and every row of `area` gets `downloaded = 0`: all stored areas count
as downloaded long ago, so each is fetched again, with its house numbers, when the user comes
by ([Download](#download): covered only by a box older than 3 days). Until then the map has no
house numbers there, and where the download cannot be made the status line says that the area
was downloaded more than 3 days ago.
Version 3 lacked `edit.base`. A version-3 database gets it with `ALTER TABLE … ADD COLUMN`, filled
with the tags stored for the object, which is the best the app can still know.
Version 2 lacked `edit.lat` and `edit.lon`; a version-2 database gets them with two `ALTER
TABLE … ADD COLUMN` statements.
Version 1 lacked `poi.member` and `edit.deleted`. A version-1 database is upgraded in place with
two `ALTER TABLE … ADD COLUMN` statements; downloaded data and pending edits are kept. Objects
downloaded before the upgrade have `member = 0` until their area is downloaded again; if such a
node turns out to be part of a way, the server says so at upload and the app copes (answer 412
in [Upload](#upload)).

Settings (last list centre and zoom, and `fresh_for`, a string: for how long a check counts,
`60d`, `6m` or `12m`; absent or anything else means `60d`) and the login token are in two small key-value stores (Android
SharedPreferences `app` and `auth`).

### Pending edits

A pending edit is stored as the *difference* to the downloaded tags, not as a full copy
(`core/osm/TagDiff.kt`): `{"check_date": "2026-12-14", "old_key": null}`. What the user sees is
always "downloaded tags + difference". Consequences:

- a fresher version of the same object can be put underneath the edit; what happens when both
  have changed the same tag is the subject of the next section;
- saving tags identical to the downloaded ones deletes the edit;
- an edited object stays in the list even if the edit means it no longer matches the POI rules.

A **pending removal** is an edit row with `deleted = 1`. Its `changes` hold only the check date
of the day the POI was found missing; whatever was pending for the object before is replaced.
An object with a pending removal is not listed. Deleting the row undoes the removal.

A **pending move** is the pair `lat`, `lon` of the edit row; the `poi` row keeps the position
the server has. An edit row may hold nothing but a move – its `changes` are then `{}` – and is
only deleted when changes, move and removal are all gone. Saving tags without naming a position
("Still here" in the preview) keeps the move that is there.

A **new POI** is described under [Storage](#storage). Being new makes it a pending edit by
itself (`Poi.isModified`). Moving it rewrites the position in its `poi` row; it has no pending
move, since there is no server position to differ from. Throwing its edit away deletes the
object with it.

### When somebody else changes the same POI

The data on the phone can be days old, and an edit can wait for hours before it is uploaded. The
app does not ask the server when a POI is opened, because that would make the user wait for
something that is rarely needed. It compares afterwards, at three moments, always with the same
rules (`core/osm/EditMerge.kt`):

1. **After every change** – "Still here", "Save", "Delete permanently…" – the POI is fetched on
   its own in the background (`GET …/<id>`, for ways and relations `…/<id>/full`). Nothing waits
   for it and nothing shows that it is going on. Without a connection, or when the server answers
   with an error, nothing happens and it is not tried again: the other two moments are still to
   come. While the POI is open in the editor the answer is kept until the editor closes. An
   answer that is not newer than what is stored by then is ignored. A POI the user added is not
   compared.
2. **When an area is downloaded.**
3. **When the upload is refused with 409.**

**The comparison** looks at three states of the tags: what the edit was based on (`edit.base`),
what the user made of it, and what the server has now.

| Situation | What happens |
|---|---|
| Only one side changed a tag | That change counts. The user is not told |
| Both made the same change | Nothing is left to upload for that tag |
| Both changed the same tag, to different values | A **conflict**: the edit is kept but not uploaded, and the user is asked. Removing a tag is a change, too |
| `check_date` differs | Never a conflict: the later day wins |
| The date of a single tag (`check_date:opening_hours`) differs | Never a conflict by itself: it goes the way of its tag |
| The object was deleted on the server | Object and edit are dropped: "… no longer exists on OpenStreetMap; your change to it was dropped". Nothing is said if the user wanted it removed anyway |
| The user wanted to remove the object and it has changed | The removal is dropped, see [Never removing what the user has not seen](#never-removing-what-the-user-has-not-seen) |
| Both moved the node | No conflict: the user's position wins, without a message |

**Tags that belong together** are decided together, as half of one version and half of the other
would be wrong:

- A main tag with and without a lifecycle prefix is one tag: `shop=bakery` changed to
  `disused:shop=bakery` by the user and to `shop=pastry` by somebody else is a conflict, although
  no key has two new values.
- The POI main keys, `name`, `brand` and `brand:*` say which business it is. If there is a
  conflict about one of them, all of them in which the two versions differ are part of the
  question. (If the user corrects the name and somebody else adds the brand, there is no conflict.)
- `operator` and `operator:wikidata`, and any other key with its `…:wikidata`.

**How a conflict is stored.** There is no flag. Normally `base` equals the stored tags of the
object. In a conflict the new version is stored as the object, while `base` keeps the old values
of the disputed tags, and that difference is the conflict (`Poi.conflicts`). Until it is settled
the user goes on seeing their own version. "Keep mine" sets `base` to the server's tags; "Take
theirs" does so too and drops the disputed changes from the edit. If somebody changes the same tag
once more after that, it is a new conflict. Ticking "Still here" leaves a conflict open.

Putting another version under an edit does not change its age (`edit.updated`), so it does not
postpone [the suggestion to upload](#suggesting-the-upload).

#### The question

A dialog, "Which version of Dupont is right?": one sentence with the day of the last edit on the
server, then for each disputed tag its key, "Yours: …" and "Theirs: …" ("(not there)" for a missing
tag), and "Anything else you changed on this POI is kept either way." Two buttons, "Take theirs"
and "Keep mine", for all the tags at once. Closing it without an answer leaves the edit waiting.
It is reached from the message "Dupont was changed by someone else too. Which version is right?",
from the preview of the POI, from the upload dialog, and on the way to the editor, which opens after the
answer.

### Upload

One changeset for all pending edits. `Repository.upload` proposes the comment and hands over to
`data/Uploader.kt`, which makes all the decisions below and reaches the database only through
the small interface `UploadStore` (store an object, delete an object, delete an edit, set an
edit's error, drop an edit's move):

1. `PUT /api/0.6/changeset/create` with the tags `comment`, `created_by=StillThere <version>`
   and `source=survey`. The answer is the changeset id as plain text.
2. For each edited object, `PUT /api/0.6/<node|way|relation>/<id>` with the complete object
   (the API replaces the whole object): attributes `changeset`, `id`, `version`, for a node
   `lat`/`lon` with 7 decimals, then the way's `<nd>` or the relation's `<member>` elements
   exactly as downloaded, then all tags. The answer is the new version number, which is stored
   together with the new tags; the edit is deleted.
   A removal, a new object and a move are sent differently, see below.
3. `PUT /api/0.6/changeset/<id>/close`, also when something went wrong in between.

All three need `Authorization: Bearer <token>`.

Edits with an open conflict are left out and reported. If there are no others, no changeset is
opened.

Objects are uploaded one by one rather than as one diff upload, so that a problem with one
object does not hold back the others:

| Answer | What the app does |
|---|---|
| 409 – somebody changed the object since it was downloaded | Fetch the current version (`GET …/<id>`, for ways and relations `…/<id>/full` to get a position), put the edit on top of it by the rules [above](#when-somebody-else-changes-the-same-poi), upload again, once. Other people's changes to other tags are kept. If both changed the same tag, the object is not sent again: the edit waits for the user's choice, and the message after the upload says so, with the action "Choose". If the fresh object already has all the changes, nothing is uploaded |
| 404 or 410 – the object was deleted | The edit and the object are removed locally; the user is told |
| 401 or 403 | The whole upload stops, the stored login is discarded, the user is asked to log in again |
| Anything else | The edit stays, with the error text; type and pencil in the preview turn red, and the editor shows the text |

**Removals.** For a node that can be deleted: `DELETE /api/0.6/node/<id>` with the same XML
body as an update but without tags – the API reads `id`, `version`, `changeset`, `lat` and `lon`
from it. Everything else is uploaded with `PUT` as above, with the tags
`markGone(downloaded tags + the removal's check date)`. Either way the object and its edit are
then removed from the local database: it is no POI any more.

| Answer to a removal | What the app does |
|---|---|
| 409 – the object was changed since it was downloaded | Nothing is removed. The current version is fetched and stored, the removal is dropped, and the user is told: "… was changed by someone else since you downloaded it, so it was not removed. Have another look at it". Unlike a tag edit, a removal is never moved onto a version the user has not seen |
| 404 or 410 – somebody else deleted it | Exactly what was wanted: object and removal are forgotten locally, without a message |
| 412 to a `DELETE` – a way or relation uses the node after all | The node is remembered as a member and, in the same upload, marked as gone with `PUT` instead |
| 401 or 403, anything else | As for tag edits |

**New objects.** `PUT /api/0.6/node/create` with the body of an update minus `id` and
`version`: `<osm><node changeset="77" lat="48.8570000" lon="2.3520000"><tag …/></node></osm>`.
The answer is the id the server gave it, as plain text. The local rows under the app's own id
are deleted and the object is stored again under the new id, with version 1, its tags, the
current time as its timestamp and no pending edit; from then on it is an object like any other.
Any refusal other than 401 or 403 leaves the POI pending with the error text – also 404 and 410,
which for an existing object would mean that it was deleted.

One gap is known: if the request reaches the server and the answer does not reach the phone, the
POI stays pending and the next upload creates it a second time. The API has no way to ask "did
my last request arrive?" short of reading the changeset back, which the app does not do.

**Moves.** A moved node is uploaded like a tag edit, with the new `lat` and `lon` in the body; a
move without any tag change is an upload too. First, though, the server is asked whether a way
uses the node – `GET /api/0.6/node/<id>/ways`, no login needed – because what the app knows
about that comes from a download that may be days old, and unlike a deletion the server would
accept the move.

| Situation | What the app does |
|---|---|
| The answer contains no `<way` | The node is uploaded at its new position; the stored object gets the new position and version |
| The answer contains a `<way` (a way without tags counts) | The node is remembered as a member, the move is dropped, and the user is told: "… is part of a way (a building outline, for example), so it was not moved". The tag changes are still uploaded, at the old position; with none, nothing is uploaded for this object |
| The node was already known to be a member | It is not asked about; the rest as in the row above. The app never stores a move for such a node, so this is a safeguard |
| 409 to the upload | As for tag edits: the current version is fetched and the edit redone on it, with the user's position. If the fresh object is already at that position and no tag change is left, nothing is uploaded |
| 404 or 410, to the question or the upload | As for tag edits: the object and its edit are removed locally, the user is told |

**The proposed comment** (`core/osm/ChangesetComment.kt`) counts the edited POIs by what
happened to them, and names them in this order: *added* (POIs the user added), *confirmed* (only
check dates changed), *updated* (everything else, naming the up to four most frequently changed
keys; a new position counts as the key `position`), *changed the type* (another kind of place by
`TypeChange.isAnotherType`, also when the old one had closed; a single one is spelled out: "changed
the type of 1 POI (amenity=restaurant → shop=supermarket)"), *moved* (the position changed and nothing
else, check dates aside), *marked as closed* / *as open again* (the main key moved into or out
of `disused:`), *removed* (pending removals). Example: "Added 1 POI; confirmed 4 POIs; updated
2 POIs (opening_hours, position); moved 1 POI; marked 1 POI as closed; removed 1 POI that no
longer exists". The user can replace it; it is cut to 255 characters.

## OpenStreetMap login

The app logs in with OAuth 2, authorization-code flow with PKCE, as a public client – there is
no client secret in the app (`data/AuthStore.kt`).

**One-time setup, per developer.** The client id is not in the source. On openstreetmap.org, go
to *My Settings → OAuth 2 applications → Register new application*:

| Field | Value |
|---|---|
| Redirect URI | `stillthere://oauth` |
| Confidential application | No |
| Permissions | "Read user preferences" (`read_prefs`) and "Modify the map" (`write_api`) |

The form ticks *Confidential application* by default. If it stays ticked, the login page works,
but swapping the code for a token fails with HTTP 401 `invalid_client` ("Client authentication
failed due to unknown client, no client authentication included, or unsupported authentication
method"), because the server then wants a client secret that the app does not send. Untick it on
the application's edit page; the client id stays the same.

Put the resulting client id into `local.properties` as `osm.oauth.clientId=…` and rebuild.
Without it the app cannot log in: the upload dialog and the menu show these instructions instead
of the "Log in" button, and uploading is not possible. Everything else works. For the sandbox, register on master.apis.dev.openstreetmap.org instead (it has
its own accounts) and add `osm.server=dev`.

**Never install a sandbox build and a live build over each other.** Both have the same application
id, so they share the database, the pending edits and the stored login, and nothing in them says
which server they came from: an invented POI still waiting from the sandbox would be uploaded to
the live map. Use an emulator for the sandbox. Uninstalling in between may not be enough, because
Android's backup can bring the database back; clear the app's storage after installing the other
build, before using it. And take `osm.server=dev` out of `local.properties` again before building a release: it applies to every
build type. The menu shows "OSM sandbox server" next to the version in a sandbox build.

**Flow.**

1. Generate a random `code_verifier` (48 random bytes, base64url without padding) and a random
   `state`; store both, because the app may be killed while the browser is open.
2. Open `<web base>/oauth2/authorize` in a browser tab (Android: Custom Tab) with
   `response_type=code`, `client_id`, `redirect_uri=stillthere://oauth`,
   `scope=read_prefs write_api`, `state`, `code_challenge` = base64url(SHA-256(verifier)),
   `code_challenge_method=S256`.
3. The browser is redirected to `stillthere://oauth?code=…&state=…`, which the system hands to
   the app (Android: an intent filter on the single-task main activity). Reject it if `state`
   differs; show `error_description` if the redirect carries an `error`.
4. `POST <web base>/oauth2/token`, form-encoded: `grant_type=authorization_code`, `code`,
   `redirect_uri`, `client_id`, `code_verifier`. The JSON answer contains `access_token`.
5. `GET /api/0.6/user/details.json` with the token gives `user.display_name` for "Logged in
   as …".

OSM access tokens do not expire. Logging out forgets the token and the name locally.

Whether a name is stored decides only whether the upload is possible; the app is used either
way ([Logging in](#logging-in)). An account is created at `<web base>/user/new`; the app only opens that page.

The web base is `https://www.openstreetmap.org` (sandbox: same host as its API).

## Map

MapLibre Native (`ui/MapPane.kt`). The street map is a vector style of
[OpenFreeMap](https://openfreemap.org), drawn from OpenStreetMap data; aerial imagery is a raster
layer that the app adds on top of it. One of the two is visible at a time.

| Layer | Source | Attribution shown on the map |
|---|---|---|
| Street map | OpenFreeMap's "Bright" style with one change (below): the asset `map/bright.json`, made from `https://tiles.openfreemap.org/styles/bright` | OpenFreeMap © OpenMapTiles Data from OpenStreetMap |
| Aerial imagery | `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}`, 256 px raster tiles up to zoom 19 | Imagery © Esri, Maxar, Earthstar Geographics |

The map can be zoomed to 21. Rotation and tilt are disabled; compass, logo and the library's
attribution button are hidden – the attribution is a text label in the map's bottom-left corner
instead. For the street map it is the wording OpenFreeMap asks for where the library's own
attribution is not shown.

**The street map.** The style names everything else the map fetches, all of it from
`tiles.openfreemap.org`: the tiles (through the TileJSON `https://tiles.openfreemap.org/planet`,
whose tile address changes with every weekly update of the data), the fonts and the icons.
There is no key, no account and no limit on use ([terms](https://openfreemap.org/tos/)). Until
2026-12-22 the street map was the raster tiles of `tile.openstreetmap.org`.

- **The style is a copy in the app**, not loaded from its address. The app's own markers are
  layers of the style, so with a style that has to be fetched first they are missing for as long
  as it cannot be: tried, a first start without a connection showed an empty map, where the copy
  shows the markers and the position on a plain background. Nor can a change on the server
  break an installed app.
- **The copy differs from OpenFreeMap's style in one thing**, made by
  `tools/build_map_style.py`: *no shops, restaurants and the like.* The three layers that draw
  them (`poi_r20`, `poi_r7`, `poi_r1`: an icon and a name each) are taken out. The app writes
  the names of its own POIs (below), and the style's stood beside them a second time, and
  beside places the app does not list. The layer `poi_transit` stays: bus stops, stations and
  airports are not POIs of the app, and their names are landmarks. The app puts its house
  numbers right below that layer, so the script stops when the style has none of that name.

  Nothing else is touched. To take over a newer version of the style:
  `python3 tools/build_map_style.py`, which fetches it, makes the change and writes the
  asset; then look at the map. The script stops instead of guessing when the style no longer
  has those POI layers. The iOS app bundles the same file.
- **The style draws no house numbers**; the app does (below). OpenFreeMap's styles never drew
  them. From 2026-12-26 to 2026-12-28 the copy had a layer for the numbers the tiles carry
  (their layer `housenumber`), put in by the script. It showed too few of them, see
  [House numbers](#house-numbers). Should OpenFreeMap's style ever get such a layer, the
  script takes it out.
- **"Bright", not "Liberty"**, the style OpenFreeMap shows first. Liberty raises the buildings
  in 3D, and even seen from straight above (tilt is disabled) their walls lean over the streets
  and their roofs stand beside the ground plans, by which a POI is placed.
- The vector tiles end at zoom 14 and are drawn sharp at every zoom above. Their coordinates are
  about 0.4 m apart at the latitude of Paris. One tile covers 1.6 km × 1.6 km there at all zoom
  levels, and it is large where the map is dense: about 650 KB over the network in the centre of
  Paris.
- House numbers were missing from 2026-12-22, when the raster tiles went, to 2026-12-26.
- The library keeps what it fetched (its cache, 50 MB unless set otherwise), so a place seen
  before shows without a connection – until the weekly update changes the tile address.

**Aerial imagery** is added in code once the style has loaded: a raster source and a layer above
all layers of the street map, hidden at first. Switching to imagery shows that layer and hides
every layer of the street map except its background – the ids of those that were visible are
noted when the style has loaded – so that the street map is neither downloaded nor drawn
underneath. The background stays, as the colour of imagery that has not arrived yet. Above zoom
19 the imagery tiles are magnified. The house numbers have a layer of their own for imagery
(below).

The app's own sources and layers (imagery, house numbers, position, markers, names) have ids
that begin with
`stillthere-`, which nothing in the style has.

**Never leave the camera on a whole zoom level.** MapLibre chooses the tiles by the whole part
of the zoom. While it animates a move that keeps the zoom – the camera following the device does
one every second – it computes the zoom anew for each frame, and at a whole level a rounding
error puts some frames just below it (16.999… for 17). The map then changes its set of tiles
from frame to frame and drops the downloads under way each time. With small raster tiles that
went unnoticed. With vector tiles it was seen on the emulator: the same tile requested and
dropped every one to three seconds, until one attempt happened to get through. On a slow
connection a tile of 650 KB may never do. The default zoom (17), the zoom of the placing mode
(18) and the end of a double tap are all whole levels.

So wherever the app sets a zoom – the start position, following the device, going somewhere
once – a zoom within 0.001 of a whole level becomes that level + 0.001, or − 0.001 at the
maximum (`offWholeZoom` in `ui/MapPane.kt`). A whole level that a gesture left behind is
corrected by the next move that follows the device. The zoom is moved upwards so that the
app's thresholds (17 to place a pin, 18 for the placing mode) are still met. MapLibre Native on
iOS shares the code that does this: apply the same rule there.

**The map servers are sent an identifying User-Agent.** MapLibre would send its own generic
one; the app gives it its own HTTP client, which adds the app's User-Agent
(`HttpRequestUtil.setOkHttpClient` in `StillThereApp.kt`). OpenFreeMap asks for one only where an
app downloads areas for offline use, which this app does not do; `tile.openstreetmap.org`
answered requests without one with "403 Access blocked" images.

**The house numbers** are the app's own ([House numbers](#house-numbers)): one source
(`stillthere-housenumbers`) and two layers on it, one of them visible at a time.

| Layer | Where | Visible |
|---|---|---|
| `stillthere-housenumbers` | Among the street map's lettering, right below its layer `poi_transit` (`NUMBERS_BELOW`): above the drawing, and below the names of bus stops, the street names and the place names, which are therefore placed first. If the style has no layer of that name: above the whole street map | With the street map |
| `stillthere-housenumbers-imagery` | Above the imagery layer, below the names of the POIs | With aerial imagery |

Both look the same. A house number tells one door of a street from the next, so it is written
to be found at a glance:

- Noto Sans Bold, the font of the POI names, so nothing more is fetched. 11 px at zoom 16.5,
  growing evenly to 15 px at zoom 19 and staying there (`NUMBER_SIZE`, `NUMBER_SIZE_FULL`,
  `NUMBER_FULL_ZOOM`). Dark brown, `#5D4037`: apart from the black of the POI names, and strong
  on the pale buildings. A white halo 1.5 px wide, which also carries it on imagery. 2 px of
  room around each number (`text-padding`).
- **From zoom 16.5** (`HOUSE_NUMBER_MIN_ZOOM`), half a level before the zoom the app starts
  at. With 17 itself, a map that zooming out and in again had left a hair further out showed
  no numbers while looking the same.
- **A number steps aside** when something stands on its place. In a street of shops a marker
  stands on nearly every number. The number is tried on its place first, then below it, above
  it, to its right, to its left, and at the four corners (`text-variable-anchor` center, top,
  bottom, left, right, top-left, top-right, bottom-left, bottom-right: an anchor names the
  side of the number that touches the place), 0.5 letter heights away (`text-radial-offset`,
  `NUMBER_OFFSET_EM`). With half its own size that moves its middle by 13 dp at most, which is
  5 m at zoom 17 and a metre at zoom 19: still the same door. With no room there either, the
  number is left out. Tried without stepping aside: at the default zoom there was no number
  left beside a row of markers.
- **It gives way** to every marker and the pin, to the names of the POIs and, on the street
  map, to the names of streets and stops. The other way round was not tried: a row of numbers
  along a house front would stand in the way of every name that crosses it.
- A tap on a number is a tap on the map beside all markers.

Until 2026-12-28 the numbers were the tiles': Noto Sans Regular, 11 to 13 px, `#85705f`, from
zoom 17, gone with the street map on aerial imagery, and missing wherever the tiles lack them.

**Drawn on top**, from the bottom up – the order matters, see "What gives way to what":

1. the names of the POIs;
2. the device position: a blue circle (`#1a73e8`, radius 7, white outline);
3. the name of the selected POI;
4. one marker per listed POI;
5. the pin of the selected POI.

**The markers.** A marker is 23.5 dp wide and has three parts, from the inside out:

| Part | Size | Colour |
|---|---|---|
| The disc with the icon | Radius 8.25 dp (`MARKER_DISC_DP`): 16.5 dp across, the size CoMaps draws its icons at | The icon's own: see [POI icons](#poi-icons) |
| The ring, which says what there is to do | 2.5 dp (`MARKER_RING_DP`) | White = needs checking, light green (`#B2FF59`) = checked, grey (`#BDBDBD`) = closed; yellow (`#FFD600`) instead of white or grey for a [long untouched POI](#long-untouched-pois) |
| A line around the ring | 1 dp (`MARKER_OUTLINE_DP`) | `#37474F`: it sets the white and the pale green off from the pale street map |

- **The ring is the only thing that says "checked"**; the disc keeps the colour of the kind of
  place. Until 2026-12-26 a marker was a plain dot of 18 dp filled with the colour of its
  state, with the yellow as a ring inside the outline.
- **A closed POI is grey all over**: besides the grey ring, its disc is `#9E9E9E`
  (`MARKER_CLOSED`) with the drawing in white, or, where the drawing stands on a white disc,
  the drawing is `#9E9E9E`. It keeps the icon of its kind: a closed restaurant shows a grey
  fork and knife.
- **A POI without an icon** has an empty disc in `#747E86` (`MARKER_PLAIN`, the grey CoMaps
  gives public services), `#9E9E9E` when closed, in the same ring.
- One bitmap for each icon, state and yellow ring that occurs (`MarkerLook`), made when first
  needed and given to the map under the name `marker-<icon>-<STATE>[-untouched]`, with `plain`
  for no icon. How one is drawn: [Drawing a marker](#drawing-a-marker).
- They are **smaller from afar**, where they stand close together: 35 % of their size up to
  zoom 14 – about 8 dp, the size the dots had there –, growing evenly to the full size at zoom
  17 (`icon-size` interpolated over the zoom; `MARKER_SMALL_ZOOM`, `MARKER_SMALL_SCALE`,
  `MARKER_FULL_ZOOM`). Below about zoom 16 the drawing can no longer be made out, and a marker
  is a dot in the colour of its kind with the ring around it.
- They may overlap. What matters more to a survey is drawn on top (`symbol-sort-key`): a POI
  that needs checking over a checked one, that over a closed one.
- The markers are not drawn before the icons have been read, which happens on a thread of its
  own when the map is created (0.4 MB of JSON): drawn before, they would all change a moment
  later. If the file cannot be read, all markers are drawn without an icon.
- Until 2026-12-26 they were 26 dp wide and carried the POI's place in a list of twelve.

**The pin.** The selected POI has no marker. In its place stands a red pin, 28 × 40 dp, its
tip on the POI's position (`icon-anchor` bottom): `#EA4335` with a white rim of 1.5 dp, so that
it shows on any ground, and in its head a disc in the colour the ring of the marker had (42 %
of the head's radius, outlined in `#B31412`), so that the pin still says whether the POI is
checked. It does not show the icon; the preview names the kind of place. It is
drawn above all markers and keeps its size at every zoom. It has a source and a layer of its
own, as has its name, so that selecting changes nothing about the other markers and names:
they are not laid out anew, and no name changes sides.

**The names.** What is written is the first line of the preview: the name, or the type for a
POI without one (`PoiLabel.onMap`). A text of more than 40 characters is cut to its first 39,
without a space at the end, and "…". Noto Sans Bold 12 px – a font of the street map's style,
fetched from the same place –, `#1B1B1B`, for a closed POI grey (`#757575`), with a white halo
1.5 px wide, so that it reads on aerial imagery too, where the names stay while the street map
goes. A line is at most 9 letter heights wide; a longer name is broken into lines.

- **Where a name stands:** to the left of its marker, as Google Maps has it for most, or else
  to its right, below it, above it – the first of these where nothing is in the way
  (`text-variable-anchor` right, left, top, bottom, with `text-radial-offset` 1.6: the marker's
  radius of 11.75 dp and a gap; with less than 1.45 a name above or below would find its own
  marker in the way). A name that fits nowhere is left out. To put the names on another
  side first, change the order of that list (`nameLayer` in `ui/MapPane.kt`).
- **Not from afar:** below zoom 15 (`NAME_MIN_ZOOM`) only the markers are drawn. They stand too
  close for names there.
- **The name of the selected POI** is dark red (`#B31412`) and is always written, at any zoom
  and whatever lies under it (`text-allow-overlap`). It still looks for a free side first.
- **What gives way to what.** The library places lettering from the top layer down, and what
  comes later must keep clear of what is there. From the top: the pin; the markers; the name
  of the selected POI; the position; the other names; the house numbers; the street map –
  except that on the street map the house numbers come after its names of streets and stops
  ("The house numbers", above). So
  - every marker and the pin are drawn (`icon-allow-overlap`), and lettering keeps clear of
    all of them (`icon-ignore-placement` off, `icon-padding` 0);
  - the selected POI's name keeps clear of the markers where it can, and the other names keep
    clear of it. (Placed above the markers it was written across a neighbouring marker.)
  - among the other names, a POI that needs checking chooses before a checked one, and that
    before a closed one; within these, in the order of the list, which is the same every time
    (`symbol-sort-key`);
  - street names and house numbers give way to a name.
- **The names have sources of their own**, with the same positions as the markers'. The font
  is fetched, and the library lays out everything of a source together, once the fonts for
  that source's lettering have come or have failed to; so in one source with the names, the
  markers would wait for a font on a slow connection. That is how the library is built, and
  was not tried. With two sources, without a connection and with an empty cache, the markers
  were there after four seconds, and the names followed when the connection was back.
- Every source is given to the map again only when what it holds has changed (`shownMarkers`,
  `shownNames`, `shownPin`, `shownPinName`, `shownGps`), not with every new position of the
  device: laid out anew, a name may come to stand on another side of its marker.
- A font that did not arrive in time leaves a gap: on an emulator that had just started, the
  request for the part of the font with "’" timed out, and "L’Appartement français" was
  written "LAppartement français", still so a minute and a half later, until a zoom had the
  names laid out anew.

Not drawn by the map but over its view, and therefore fixed on the screen: the pin of the
[placing mode](#choosing-a-position). The centre of the view is where the camera looks only as
long as the map has no padding; give it none.

A marker stands where the user has the POI (`Poi.position`), so a moved one shows at its new
place before the upload.

**Taps.** A tap looks for markers, names and the pin within 14 dp: a tap on a name is a tap on
its marker. Several can match, because the query returns every marker whose icon or name
touches that box; the one whose position is closest to the finger wins. It selects that POI; a
tap that finds none ends the selection ([Main screen](#main-screen)). A long press
anywhere starts adding a POI there. None of this happens in the
[placing mode](#choosing-a-position).

**Revealing the selected POI** (`MapHolder.reveal`). The preview covers the lower part of the
map. When the selected POI lies under it, or less than 56 dp above it (`REVEAL_CLEAR_DP`: the
room for the "my location" button and the status line, which ride on the sheet), the map moves up in 300 ms, just
as far as it takes. In the same move it goes sideways when the POI is less than 88 dp
(`REVEAL_SIDE_DP`) from the left or right edge, where that button is. This is what Google Maps does
when a place is tapped low on the screen. A POI that needs no move up is left where it is,
whatever its distance from the sides. So is one that is not in view at all: the user has gone
elsewhere. And nothing moves while tracking: the next position of the device would take the
map back, and a tap must not end the tracking. The move is the app's own, so it does not count
as a gesture of the user.

**Camera.** While tracking, the camera follows the device position with a 600 ms animation (the
first position is jumped to). If the map is zoomed out further than zoom 14 when a position
arrives, it jumps to zoom 17.
A camera move counts as "by the user" – which turns tracking off and makes the map centre the
list centre – only when the library reports a gesture as its cause.

**Going somewhere once.** The placing mode sends the map to a position with a minimum zoom
(`MapFocus`): a 400 ms animation to that point, at the larger of the current zoom and the
minimum. An order for where the map already is (within 0.5 m, zoomed in enough) is not sent,
because a map that does not move never reports that it came to rest.

**What the map reports** (`MapCallbacks` in `ui/MapPane.kt`), and what the placing mode builds
on it:

| Report | When | Used for |
|---|---|---|
| moved by the user, with centre and zoom | A gesture of the user has ended; never for a move on the app's order | Tracking goes off, and the middle of the map becomes the list centre |
| moving | A gesture or an animation starts | The pin is not to be trusted: confirming is disabled |
| idle, with centre, zoom and the area in view | A gesture or an animation has ended; once when the map is ready | Confirming is enabled again; which POIs are shown; in the placing mode the list centre moves to the pin |
| changed, with centre, zoom and the area in view | After every completely drawn frame | The position and zoom the placing mode works with; which POIs are shown, while the map is still moving |

Until 2026-12-26 there was a fifth report, "user gesture", for the start of a gesture and for
the mouse wheel: it closed the quick menu. Nothing closes with a gesture any more.

Two properties of MapLibre made the third report necessary, and both will be met again on iOS
or behave differently there, so check them:

- A zoom with a mouse wheel (emulator, tablet with a mouse) starts no "moving" and ends in no
  "idle". With idle alone, the panel still believed in zoom 18 after the map had been zoomed
  out to 16, and the markers of what a wheel brought into view would be missing.
- The camera position the library hands out is a copy that it refreshes after a completely
  drawn frame and at the end of gestures and animations. Asked for at the "camera did change"
  event, it is still the previous one. A listener for finished frames, which runs after the
  library's own, gets the current one.

Should an "idle" ever fail to come after a "moving", the pin is trusted again after 1.5 s
(`SETTLE_TIMEOUT_MS`) instead of never.

## POI icons

A marker on the map shows what kind of place its POI is, with the icons of
[CoMaps](https://www.comaps.app) (the community's fork of Organic Maps, source code at
`https://codeberg.org/comaps/comaps`): a fork and knife on orange for a restaurant, a T-shirt on
purple for a clothes shop, a pill on red for a pharmacy. Both the drawings and the choice of
one for a tag are CoMaps'. Somebody who knows that map reads this one at once, and the icons
are free to use (Apache-2.0, see [Credits and licences](#credits-and-licences)).

Nothing of CoMaps runs in the app and nothing is fetched. A script, run by hand, turns its
icons and rules into one file the app carries, `map/poi_icons.json` (0.4 MB, 305 icons, 567
rules; an asset beside the map style). The iOS app bundles the same file.

### The file

One JSON object. Each icon and each rule stands on a line of its own, so that a newer version
shows as a readable change.

| Key | Content |
|---|---|
| `source` | Where the icons are from: the address and the revision of the copy of CoMaps |
| `licence` | The licence, the copyright holders, and that the icons were changed |
| `icons` | An object: the name of an icon (CoMaps' file name without `.svg`, `restaurant-m`) → the icon |
| `rules` | A list: which tags have which icon |

**An icon** is `{"disc": "#ec955e", "shapes": [...]}`.

- `shapes` are outlines, to be drawn in their order. They are given in the frame of the
  marker's disc: **the disc is the circle of radius 1 around (0, 0)**, x to the right, y down.
- `disc` is the colour CoMaps gives the disc under this drawing. 221 icons have it; their
  drawing is white. The other 84 have no `disc`: in CoMaps they are a drawing alone (a grey
  bank card for a cash machine, a blue drop for drinking water), and here they stand on a white
  disc, fitted into it.

**A shape:**

| Key | Meaning | When missing |
|---|---|---|
| `d` | The outline: commands and numbers with one space between them. `M x y` (start), `L x y` (line), `Q x1 y1 x y` (quadratic curve), `C x1 y1 x2 y2 x y` (cubic curve), `Z` (close). All coordinates absolute; nothing else occurs | – |
| `fill` | The colour to fill it with, `#rrggbb` | Not filled |
| `evenodd` | `true`: fill by the even-odd rule | Non-zero rule |
| `stroke` | The colour of a line along it | No line |
| `width` | The width of that line, in the units of the coordinates | – (always there with `stroke`) |
| `cap` | The line's ends: `round` or `square` | `butt` |
| `join` | The line's corners: `round` or `bevel` | `miter` (limit 4, SVG's default) |
| `alpha` | Opacity of the whole shape, 0 to 1 | 1 |

The outlines need no SVG reader: circles, rectangles, arcs, relative coordinates, transforms and
inherited attributes of the SVG files are worked out by the script. An app only moves, draws
lines and curves, and closes.

**A rule** is `{"tag": "amenity=place_of_worship", "also": ["religion=christian"], "icon": "christian-m"}`.

- `tag` is the condition the rule is found by: `key=value`, or `key` alone for any value of
  that key. Its key is always one of those a POI's main tag can have (amenity, shop, craft,
  tourism, club, office, healthcare, leisure, emergency, attraction, military, xmas:feature).
- `also` (optional) lists further conditions on the POI's tags, all of which must hold:
  `key=value`; `key` – the tag is there and is not `no`; `!key` – the tag is missing or is
  `no`.

### Which icon a POI has

`PoiIcons.nameFor(tags)`:

1. Take the POI's main tag as everywhere else in the app (`PoiKind.mainKey`,
   [What counts as a POI](#what-counts-as-a-poi)), without a lifecycle prefix: a closed bakery
   (`disused:shop=bakery`) has the icon of a bakery. Of several values only the first counts
   (`bakery;cafe`), as for the label. The other tags are looked at as they are, with the main
   tag added without its prefix.
2. Among the rules with `tag` = that key and value whose `also` all hold, take the one with the
   most conditions in `also`; of equal ones, the first in the file.
3. If there is none, do the same with the rules whose `tag` is the key alone. CoMaps has such
   an icon for `shop` (a bag), `office` (a briefcase), `craft`, `club` and `attraction`.
4. If there is none either, the POI has no icon and its marker an empty disc
   ([Map](#map)). That is so for an amenity, a tourism or a leisure value CoMaps does not know.

Only rules about the main tag are looked at: a café that also has `shop=bakery` has the cup.

### Drawing a marker

`markerBitmap` in `ui/MapPane.kt`, for one icon, state and yellow ring. Sizes and colours are
in [Map](#map). On a transparent square of 23.5 dp (rounded up to whole pixels), around its
middle:

1. a filled circle of radius 11.75 dp in `#37474F` (the line around the ring);
2. a filled circle of radius 10.75 dp in the colour of the ring;
3. a filled circle of radius 8.25 dp, the disc: the icon's `disc`; white for an icon without
   one; `#747E86` for no icon; `#9E9E9E` for a closed POI unless the disc is white;
4. the icon's shapes in their order, with the coordinate system moved to the middle and
   scaled by the disc's radius, so that 1 is 8.25 dp – line widths are scaled with it. Each is
   filled, if it has `fill`, and then stroked, if it has `stroke`, with its `alpha`. For a
   closed POI every colour that is not `#ffffff` becomes `#9E9E9E`.

All with anti-aliasing. A bitmap is made on the main thread, when its marker is first needed.

### Where the rules and icons come from

`python3 tools/build_poi_icons.py --comaps <a copy of the CoMaps source code>` writes the asset
(standard library only; the Gradle build does not run it, the result is committed). It reads
four things under `data/` there and repeats what CoMaps does with them when it builds its
maps:

1. **`replaced_tags.txt`** – tags CoMaps treats as another tag (`shop=ice_cream` as
   `amenity=ice_cream`, `office=notary` as `office=lawyer`). Each rule about the new tag gets a
   copy about the old one, where the old key is one a POI's main tag can have.
2. **`mapcss-mapping.csv`** – CoMaps' types and the tags that make an object one. A type can
   be reached by several taggings (`amenity=doctors` or `healthcare=doctor`; `shop=clothes` or
   `shop=fashion`); the first is the one the style is written against. Types marked as
   deprecated or moved are left out.
3. **`styles/default/include/Icons.mapcss`** – the icon of each type. A type's icon is that of
   the last rule of the file that applies to it at the closest zoom (20), as in CoMaps, where a
   later rule overrides an earlier one. `icon-image: none` and `zero-icon.svg` mean no icon.
4. **`styles/default/light/symbols/*.svg`** – the icons, from the light style.

A rule of the asset is one tagging of one type that has an icon, if it asks for one of the keys
a POI's main tag can have; that condition becomes its `tag`, the others its `also`. Rules for
kinds of object the app does not list (parking, benches) are in the file too: the script knows
the keys but not which values the app lists, so a change of
[what counts as a POI](#what-counts-as-a-poi) needs no new file.

**Converting an icon.** The SVG is read with its groups, transforms, `style` attributes and
inherited fill and stroke; paths, circles, ellipses, rectangles, polygons and polylines become
outlines of lines and curves (an arc becomes cubic curves of at most a quarter turn each). Then:

- If the first two shapes are concentric filled circles, the first white and partly
  transparent, the second opaque and a little smaller (CoMaps' pale rim and coloured disc,
  drawn as `<circle>` or as a path), the second gives `disc` and the frame: its centre becomes
  (0, 0) and its radius 1. Both circles are left out; the marker has a ring of its own.
- Otherwise the drawing is fitted into the disc: the middle of its bounding box becomes (0, 0),
  and it is scaled so that its farthest point is at 0.8 (`BARE_FILL`). The drawings on CoMaps'
  own discs reach about 0.7.
- Coordinates are written with three decimals.

The script stops instead of guessing when an icon uses something it cannot convert (a gradient,
an element it does not know), when a selector of the style is written in a way it does not
know, or when it finds fewer than 300 rules or 150 icons. `clip-path` is ignored: the three
icons that have one clip to their own frame.

**Looking the icons over.** `--sheet icons.svg` also writes a picture of every icon, the
original beside the marker as the app draws it – to check, checked and closed. After taking
over a newer CoMaps, look at it (on a Mac without an SVG viewer at hand:
`qlmanage -t -s 2500 -o <folder> icons.svg` makes a PNG) and then at the map.

**The colours** are CoMaps' and mean the group a place belongs to:

| Disc | Group | Icons |
|---|---|---|
| `#BE75A3` purple | Shops | 71 |
| `#51AB8C` green | Sport | 30 |
| `#747E86` grey | Public services: bank, post office, school, police, toilets | 28 |
| `#AA96BC` lilac | Crafts and offices | 25, and one in `#A389BC` |
| `#EB785D` red-orange | Entertainment: cinema, theatre, nightclub | 18 |
| `#9C6136` brown | Culture and religion: museum, gallery, places of worship | 16 |
| `#D85961` red | Health: pharmacy, doctor, dentist, hospital | 14 |
| `#6D544C` dark brown | Places to stay: hotel, hostel, camp site | 7 |
| `#EC955E` orange | Food and drink: restaurant, café, bar, pub, fast food, ice cream | 6 |
| `#0797B8` blue | Water: swimming, marina | 5 |

The green of the sport discs is not the green of a checked POI, which is paler and is the
ring, not the disc.

**What differs from CoMaps:**

- CoMaps gives an object every type its tags make it and shows the icon of the one its
  priorities rank first. The app looks at the main tag only.
- CoMaps shows a closed shop (`disused:shop`) with one icon for all closed businesses and no
  other closed place at all. The app keeps the icon of the kind and makes it grey.
- CoMaps draws a place without an icon as a name alone. The app draws an empty disc: every POI
  has a marker to tap.
- The icons are those of the closest zoom and of the light style. CoMaps' smaller variants
  for far zooms and its dark style are not taken over: from afar the markers are scaled down.

## Location

`data/LocationSource.kt` uses the platform's own location manager, not Google Play services, so
the app also runs on devices without them. It listens to every provider that exists among
fused, GPS and network. A new fix replaces the current one when it comes from the same provider
as the current one, when it is at least as accurate, or when the current one is more than 10 s
older – so a coarse network fix does not push out a recent precise one, and the provider in
use can always follow up on itself.
Listening to only the fused provider is not enough: on an emulator fed with GPS positions it
stayed silent.

**The app is of little use with a vague position, so the satellite receiver is kept busy for
as long as anybody is listening.** Every provider is asked with a request of the quality "high
accuracy" (`LocationRequest.QUALITY_HIGH_ACCURACY`), every second, with no minimum distance: a
fix that gets better while the phone stands still is wanted too. The older way of asking, with
an interval and a distance alone, counts as "low power" for every provider but GPS, and a
fused provider then leaves the satellites alone. (Until 2026-12-15 the minimum distance was
1 m and the request had no quality.)

The updates run **only while the app is on screen**: from the activity's `ON_START` to its
`ON_STOP` (`start`, `stop`), and `start` once more when the permission is given. Off screen the
app does not use the position at all. After a long time away the first exact fix therefore takes
as long as the satellite receiver needs, some twenty seconds at worst. Until then the app has
the last position the system knows, which `start` offers before the updates begin, and that
is where the map goes when the app [comes back on screen](#main-screen). (From 2026-12-15 to
2026-12-17 a foreground service kept the GPS running in the background; it was removed together
with its three permissions, see the change log.)

Besides the best fix of all providers (`location`, which the map and the list use) the source
publishes the fixes of the GPS provider alone, as they come (`satellite`). The survey takes
its positions from there.

Fine and coarse location are requested together (Android demands that) when the main screen
shows for the first time. Without the precise location, or with the phone's location switched
off, the app stays shut: see [The GPS gate](#the-gps-gate). With the approximate location alone
the source does not listen at all: updates asked for then would stay approximate even after the
precise location is allowed.

## Survey

**It is off until the user switches it on** – in the menu, or with a yes to
[the invitation](#the-invitation) – so that a new user is asked nothing about it. Switched
on, the app notes while it is on screen which cell towers and Wi-Fi networks the phone hears where,
and sends the notes to two public databases: **BeaconDB**, which needs no account, from the
start, and **OpenCelliD** once the user has entered an access token. Nothing of it is shown: no
map, no list of scans – three switches, a field for the token, a few lines of status, and a
button in the corner of the map that pauses it.

It follows the app **Network Survey** (`com.craxiom.networksurvey`, Apache-2.0), whose
"community upload" does the same; its source was read for the file formats, the rules for what
is worth keeping and the way server answers are understood. What was changed on purpose is
listed under [Differences from Network Survey](#differences-from-network-survey).

Files: `core/survey/` (rules and formats, pure Kotlin, tested), `data/survey/` (scanning, the
queue, sending, the settings), `ui/SurveyUi.kt`.

### When it records

All of this has to hold (`SurveyController`, `SurveyPrefs.recording`):

- the app is on screen (from `ON_START` to `ON_STOP`) and the [GPS gate](#the-gps-gate) is open;
- at least one of the switches "Wi-Fi networks" and "Cell towers" is on (`SurveyPrefs.wanted`);
  in a new install both are off;
- it is not paused.

`SurveyHost` tells the controller when the app comes on screen and leaves it (`appVisible`,
`appHidden`). In between, the controller hands every satellite fix to the one `SurveyCollector`
there is, and a changed switch takes effect at once. When the app leaves the screen nothing more
is recorded, not even the answer to a scan that was still asked for. There is **no service, no
notification and no use of the position in the background**, so neither the permissions for
those nor the declaration Google Play asks for with a foreground service are needed.

The collector remembers where the last kept scan was taken for as long as the app's process
lives. Looking at the phone again on the same spot therefore records nothing new.

**The pause** (`paused`) is set by the [corner button](#the-button-on-the-map) and ends with
another tap or when the app is next **started**: `MainActivity.onCreate` without saved state (a
launch that creates the screen anew: the first after the phone or the app was restarted, after
the app was swiped out of the recent apps, or after it was left with Back) calls
`SurveyController.appStarted()`. Bringing an app that is still open back to the front is not a
start (the activity is `singleTask`), nor is Android recreating the screen after turning the
phone. To record nothing for good, the two switches in the settings are there.

Permissions and features in the manifest, besides those the app had:

| Entry | For |
|---|---|
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Reading the result of a Wi-Fi scan, asking for one |
| `ACCESS_NETWORK_STATE` | "Wi-Fi only": knowing whether the connection in use is Wi-Fi or the mobile network |
| `uses-feature` telephony, wifi, location.gps, all `required="false"` | So that a tablet without a mobile radio can still install the app |

Cell towers need no permission beyond the precise location; the app does not ask for
`READ_PHONE_STATE`.

### The button on the map

A small floating button in the **top left** corner of the map, 8 dp from the edges
(`SurveyButton`; the top right is taken by the menu). It shows a dot with two arcs on each
side (`ic_survey.xml`) in the primary colour while recording is on, and the same picture
struck through and greyed (`ic_survey_off.xml`) while it is paused. **With both recording
switches off there is no button**: there would be nothing to pause. A tap switches, and says so
in a snackbar:

| Tap while | Effect | Message |
|---|---|---|
| recording | pauses, and sends what waits | "Recording paused until the app is next started" |
| paused | goes on | "Recording cell towers and Wi-Fi networks along the way" (or only one of the two, as the switches stand) |

Screen readers hear "Recording cell towers and Wi-Fi networks. Pause it" / "Recording is
paused. Go on".

### The invitation

Nothing about the survey is asked at the first start. Somebody who has come to use the app
often is invited to switch the recording on, and reminded now and then for as long as nothing
is recorded (`SurveyInvite.due`). With `daysUsed` counted as under
[the suggestion](#a-suggestion-for-those-who-use-the-app-often) – days of use, not of the
calendar – the dialog is due when both recording switches are off and

- the user has never decided anything about the recording (`decidedDay` is 0) and the app has
  been used on at least **3 different days** (`MIN_DAYS`), or
- the user has decided, and the app has been used on **30 more days** since
  (`REMIND_AFTER_DAYS`).

**A decision** is an answer to this dialog, either one, or a change of one of the two recording
switches in the [settings](#settings); each stores the count of days of that moment
(`decided_day`, never less than 1). So "Not now" is good for thirty days of use, and so is
switching the recording off by hand: the app does not ask again the next day for what was just
refused. Somebody who records is never invited.

The wording, short because it comes unasked – what is recorded, whom it helps, how to stop it:

> **Help two open projects?**
>
> You use Still There often. While it is on screen, it can record the cell towers and Wi-Fi
> networks along your way, for two public projects:
>
> • BeaconDB is what major Linux distributions use to tell a laptop or a phone where it is, for
> free.
>
> • OpenCelliD is open data: a map of the world's cell towers that anyone may download and use.
>
> (small) Sent are positions along your way with the towers and networks heard there, without a
> name or an account. A button on the map pauses it, and the menu switches it off again, under
> “Cell towers and Wi-Fi”.

| Button | Effect (`SurveyPrefs.invited`) |
|---|---|
| **"Turn on"** | Both switches on; recording starts at once and the [button](#the-button-on-the-map) appears on the map |
| **"Not now"**, Back, or a tap beside the dialog | Nothing changes |

Both store `decided_day`. There is no "never ask again": the reminder is rare enough, and the
dialog has to stay short. The two sentences about the databases are the ones of the settings
dialog (`ABOUT_BEACONDB`, `ABOUT_OPENCELLID`); the request for this feature asked for a message
that says what the two are, and that it helps the major Linux distributions and an open-data
project.

The dialog waits while the user is in the middle of something (`mayAsk`, see
[What the app asks, and when](#what-the-app-asks-and-when)) and is not shown before the
[GPS gate](#the-gps-gate) is open. On an ordinary phone held upright all of it shows without
scrolling.

**Up to version 0.3 the app asked at its first start** and recorded unless the answer was no
(a dialog "Do you want to help two public projects?" with a switch that was on to begin with;
three wordings on 2026-12-15). That dialog is gone. A port needs none of this paragraph; an
update of an installed app does, see the end of [Settings](#settings).

### Settings

The menu dialog has a section "Cell towers and Wi-Fi" whose button **"Cell towers and Wi-Fi…"**
opens a dialog of that name. The line above the button says how things stand
(`surveyMenuLine`):

| The switches | Line |
|---|---|
| Both off | "Off. Switched on, the app records cell towers and Wi-Fi networks along the way, for BeaconDB and OpenCelliD." |
| Only "Wi-Fi networks" on | "Recording Wi-Fi networks along the way, for BeaconDB." (Wi-Fi networks go to BeaconDB alone) |
| "Cell towers" on, alone or with Wi-Fi | "Recording cell towers along the way, for BeaconDB and OpenCelliD." / "Recording cell towers and Wi-Fi networks along the way, …" |

The dialog, top to bottom – what can be changed first, the explanation last:

1. Heading "Record while the app is on screen", then the switch **"Wi-Fi networks"** ("Sent to
   BeaconDB.", or "Wi-Fi is switched off on this phone, so none are heard." when neither Wi-Fi
   nor Android's "Wi-Fi scanning" is on) and the switch **"Cell towers"** ("Sent to BeaconDB.
   With a token below, to OpenCelliD as well." / "Sent to BeaconDB and OpenCelliD.").
2. In red, when something is to be recorded and the button on the map has paused it: "Paused
   with the button on the map, until the app is next started."
3. Heading "Send", then the switch **"Over Wi-Fi only"**, off by default ("Off: scans are also
   sent over mobile data." / "Scans wait until the phone is on Wi-Fi."). Switching it off
   sends what was waiting, if an upload is due.
4. The field **"OpenCelliD access token"** (one line, fixed-width letters, shown as typed,
   no autocorrection; spaces and line breaks are dropped as they are typed or pasted), the note
   "Your own token, which is free: sign up at opencellid.org and copy it from your account
   page. Without one, cell towers go to BeaconDB only." and the button "Open opencellid.org".
   The token is stored when the dialog closes, not letter by letter – half a token would only
   be refused – and a changed token starts an upload at once.
5. Status, only once something was recorded: [how many Wi-Fi networks were seen
   today](#the-networks-of-the-day); "N scans waiting to be sent, M sent so far.";
   with "Over Wi-Fi only" on, scans waiting and the phone not on Wi-Fi: "The phone is not on
   Wi-Fi: they wait until it is." (it comes and goes as the connection changes, while the
   dialog is open); on
   an emulator "This is an emulator. Its cell tower and its Wi-Fi network are not real, so
   nothing is sent from it."; and what went wrong last time, if anything: "OpenCelliD does not
   accept this access token. Cell towers wait until it is corrected." (red), "OpenCelliD turned
   down some of the scans." / "BeaconDB turned down some of the scans." (red), "OpenCelliD
   could not be reached last time. The app tries again." / the same for BeaconDB (grey).
6. While Wi-Fi networks are recorded and Android limits Wi-Fi scans: a yellow box "Hear more
   Wi-Fi networks" with the steps of [the suggestion](#a-suggestion-for-those-who-use-the-app-often)
   and its button.
7. Heading "Where it goes": the sentence about other devices, the two sentences about
   BeaconDB and OpenCelliD as in [the invitation](#the-invitation), and the small print about
   what is sent, here in full: "Sent are positions along your way with the towers and
   networks heard there. No name and no account go with them. Hidden networks, and networks
   whose owner opted out with “_nomap” in the name, are left out."

"Done" closes it. Settings are kept in the preferences file `survey`:

| Key | Type, default | Meaning |
|---|---|---|
| `paused` | boolean, false | Nothing is recorded; set back to false at every start of the app |
| `wifi`, `cells` | boolean, false | What is recorded |
| `wifi_only` | boolean, false | Send only while the phone is on Wi-Fi |
| `opencellid_token` | string, empty | The user's token |
| `decided_day` | int, 0 | What `use_days` was when the user last answered [the invitation](#the-invitation) or changed one of the two recording switches; 0 = never |
| `use_days`, `last_use_day` | int 0, ISO date | See the suggestion below |
| `throttle_hint_day` | int, 0 | What `use_days` was when the suggestion was last shown; 0 = never |
| `sent` | long, 0 | Scans sent so far, for the status line |

**An install of version 0.3 or earlier** has a key `intro_seen` in this file, from the
question that was asked at the first start, and recorded by default. The first read after the
update turns that into the new settings and removes the key
(`SurveyPrefs.afterQuestionAtFirstStart`), so that nobody records who has not said yes, and
nobody who said no is asked again at once:

| Stored by the old version | After the update |
|---|---|
| `intro_seen` false: the question was never answered | `wifi` and `cells` false, whatever they were. The invitation comes by its rule |
| `intro_seen` true, a switch on: the answer was yes | Unchanged: recording goes on |
| `intro_seen` true, both switches off: the answer was no | `decided_day` = today's count, so the invitation waits thirty days of use |

### What is recorded

Nothing runs on a timer. **Every satellite fix is the occasion to ask for a scan**, if the
phone has moved on since the last scan of that kind that was kept; the answer is paired with
the position the phone has when it arrives. Without a good fix – indoors, say – nothing is
scanned and nothing recorded, and standing still costs no scans at all.

**The position** comes from the GPS provider only (`LocationSource.satellite`), never from
the fused or the network provider: a position worked out from Wi-Fi networks and cell towers
must not be used to say where Wi-Fi networks and cell towers are. A mock position
(`Location.isMock`) is ignored. A fix may give a scan its position when all of this holds
(`SurveyRules.usable`):

| Rule | Constant |
|---|---|
| accuracy known and at most 50 m | `ACCURACY_LIMIT_M` |
| not older than 5 s when the scan arrives | `MAX_FIX_AGE_MS` |
| latitude and longitude in range, and not both within 1° of zero | "no position" is often written 0, 0; BeaconDB drops those too |

Latitude and longitude are rounded to 7 decimals, the altitude to 0.1 m. Speed, heading and
altitude are recorded only when the fix has them.

**Pacing** (`ScanPacer`, one per kind of scan). A scan is asked for when the phone is at least
the minimum distance from where the last kept scan was taken (or none was kept yet) and the
interval since the last request is over. An arriving result is kept under the same distance
rule, so results of scans other apps asked for are used too.

| | Minimum distance | Interval between requests |
|---|---|---|
| Cell towers | 35 m (`CELL_MIN_DISTANCE_M`) | 5 s (`CELL_INTERVAL_MS`) |
| Wi-Fi networks | 10 m (`WIFI_MIN_DISTANCE_M`) | 10 s (`WIFI_INTERVAL_MS`); 31 s (`WIFI_INTERVAL_THROTTLED_MS`) while Android limits scans |

Android lets an app ask for four Wi-Fi scans in two minutes and refuses every further one
until the two minutes are over. 31 s keeps the app just under that; on foot it means a scan
about every 40 m. The limit is read from `WifiManager.isScanThrottleEnabled`.

**Cell towers** are asked for with `TelephonyManager.requestCellInfoUpdate`. GSM, UMTS
(WCDMA), LTE and NR cells are taken, CDMA and TD-SCDMA are not. A cell is kept only when it can
be told from every other cell in the world (`SurveyRules.cell`) – neighbouring cells usually
come without country and network and are dropped. Android writes "unknown" as the largest
integer, some phones as 0 or -1; the ranges catch all three.

| | GSM | UMTS | LTE | NR |
|---|---|---|---|---|
| MCC / MNC | 1–999 / 0–999 | same | same | same |
| Area (LAC or TAC) | 1–65533 | 1–65533 | 1–65533 | 1–16777213 |
| Cell id | 1–65535 | 1–268435455 | 1–268435455 | 1–68719476735 |
| Code (PSC or PCI), optional | – | 0–511 | 0–503 | 0–1007 |
| Signal in dBm, optional | −113…−51 | −121…−25 | −140…−43 (RSRP) | −156…−31 (SS-RSRP) |
| Timing advance, optional | 0–219 | – | 0–1282 | – |

A cell measured more than 10 s ago (`MAX_CELL_AGE_MS`) is dropped: the modem repeats its last
measurement when asked too soon. An optional value out of range is left out and the cell kept.
The same cell listed twice (once per SIM) is kept once. Whether the phone is registered with
the cell is noted (`serving`).

**Wi-Fi networks** are asked for with `WifiManager.startScan` and read when Android announces
a finished scan (`SCAN_RESULTS_AVAILABLE_ACTION` with `EXTRA_RESULTS_UPDATED` true). An access
point is kept (`SurveyRules.wifi`) when

- its name is not hidden (missing, empty or only NUL characters) and contains neither
  `_nomap` nor `_optout`, anywhere and in any case. `_nomap` at the end of a name is how the
  owner of an access point asks location services to leave it out; like Network Survey and
  the BeaconDB server the app is more generous than that. The name is read as UTF-8 from its
  bytes;
- its address has the form `aa:bb:cc:dd:ee:ff` (stored in lower case) and is not all zeros,
  all `ff`, or `02:00:00:00:00:00`, which Android shows in place of a real one;
- it was heard at most 8 s ago (`MAX_WIFI_AGE_MS`): the list Android hands out also holds the
  access points of earlier scans, and those were heard somewhere else.

Frequency (2400–7200 MHz) and signal (−150…−1 dBm) are optional. One address is kept once.

A scan without any cell or access point left is not stored.

### The queue

Scans wait in a database of their own, `survey.db` (version 2), which is **left out of cloud
backup and of device transfer** (`backup_rules.xml`, `data_extraction_rules.xml`): it is a
record of where the user walked.

```sql
CREATE TABLE report (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  kind TEXT NOT NULL,                 -- 'cell' or 'wifi': a scan is one or the other
  time INTEGER NOT NULL,              -- when the scan was read, ms since 1970
  lat REAL NOT NULL, lon REAL NOT NULL,
  accuracy REAL NOT NULL,             -- metres
  altitude REAL, speed REAL, heading REAL,   -- NULL when the fix did not have them
  age INTEGER NOT NULL DEFAULT 0,     -- how old the fix was when the scan was read, ms
  items TEXT NOT NULL,                -- JSON array of the cells or access points
  beacondb INTEGER NOT NULL DEFAULT 0,       -- 1 when BeaconDB has it
  opencellid INTEGER NOT NULL DEFAULT 0)     -- 1 when OpenCelliD has it
```

`items` is written by `ReportJson` with short keys. A cell: `r` (`GSM`, `UMTS`, `LTE`, `NR`),
`mcc`, `mnc`, `a` (area), `c` (cell id), and when known `p` (code), `s` (signal), `ta`, then
`sv` (serving) and `age` (ms between the modem's measurement and the scan being read). An
access point: `m` (address), `n` (name), when known `f` (frequency) and `s` (signal), and
`age`. An entry that cannot be read is skipped, not the whole scan.

A row is deleted as soon as every database that is to get it has it. At most 20 000 rows are
kept (`MAX_WAITING`: some forty hours of walking, 40 MB at the very most – with "Wi-Fi only"
scans can wait for days); beyond that the oldest go, sent or not.

### The networks of the day

The status lines of the [settings](#settings) say how many Wi-Fi networks were seen today: "128
Wi-Fi networks seen today.", "1 Wi-Fi network seen today.", and nothing from midnight until the
first scan.

Counted are the **different access points recorded** since midnight in the phone's time zone,
told apart by their address. One passed twice counts once; a router with two bands has two
addresses and counts twice. What is not recorded is not counted either: hidden and opted-out
networks, and everything heard without a good satellite fix or without having moved (see
[What is recorded](#what-is-recorded)).

The queue cannot be counted for this, as its rows go once they are sent. The addresses of the
day are therefore kept in a second table of `survey.db`, without place or time (new in
version 2; the upgrade only adds the table):

```sql
CREATE TABLE wifi_today (
  mac TEXT PRIMARY KEY,
  day TEXT NOT NULL)                  -- ISO date, local time
```

`SurveyStore.wifiSeenOn(day, wifi)` deletes the rows of every other day, adds the addresses of
a scan and returns the number of rows. It is called for every stored scan and when the settings
dialog opens, so nothing has to listen for midnight. The number survives restarts of the app and
the phone. Arriving in a time zone where it is another day starts it again as well.

### Sending

Nothing is scheduled. An upload is tried when a scan is stored, when the app comes on screen,
when it is paused, when the phone comes onto Wi-Fi and when the user presses "Upload" in the
[upload dialog](#upload-dialog) – but at most every 5 minutes (`UPLOAD_INTERVAL_MS`), except
after a pause, a changed token or "Upload", which send at once. Leaving the app is not an
occasion: Android may freeze the app moments later, and looking at the phone a hundred times a day
would make as many requests. What was recorded last goes the next time the app is open. The
last one is for the user who is uploading anyway: the scans go along with the edits, each to
their own server, and neither waits for the other or fails with it. "Wi-Fi only" (below) holds
for it too. It runs on a background thread, one upload at a time. What could not be sent waits for
the next occasion.

**Wi-Fi only.** By default scans go over whatever connection the phone has. With the setting
`wifi_only` on, an upload is not even tried – and does not count for the 5 minutes – unless
the phone is "on Wi-Fi" (`SurveyController.onWifi`): the network Android currently uses for the
internet has the capabilities *internet* and *validated* (the internet really answers; this
is not the login page of a hotel), runs over Wi-Fi or a cable, and not over the mobile
network. A VPN lists what it runs over, so one over the mobile network is not Wi-Fi. The state
is kept up to date by a callback on the default network (`registerDefaultNetworkCallback`),
which lives as long as the app's process; the change from "not on Wi-Fi" to "on Wi-Fi" is the
occasion "comes onto Wi-Fi" named above. If the state cannot be read, the phone counts as not on Wi-Fi.
A phone that comes home with the app closed sends the next time the
app is opened: there is still no scheduled job.

`SurveyUploader.run(token)` sends to each database on its own, in batches of 100 scans
(`BATCH`), at most 200 batches a run (a full queue):

1. everything not yet marked for BeaconDB, to BeaconDB;
2. if there is a token: the cell scans not yet marked for OpenCelliD, to OpenCelliD;
3. rows that are done are deleted: marked for BeaconDB and – when there is a token and the row
   is a cell scan – for OpenCelliD.

A batch the server took is marked at once, so a database never gets a scan twice. A batch the
server looked at and refused is marked too: it would be refused again and would hold up
everything behind it. Any other failure ends the run for that database and leaves its rows
waiting; the other database goes on. Without a token, cell scans are finished with BeaconDB
alone; cells that waited for a token leave when the token is removed.

**From an emulator nothing is sent**, ever (`SurveyController.isEmulator`: hardware `ranchu`
or `goldfish`, a product name starting with `sdk_`, or a fingerprint starting with `generic`).
An emulator hears one invented cell tower and one invented Wi-Fi network wherever its position
is set to; they are recorded, so the app can be tried, and stay in the queue.

Both requests carry the app's User-Agent (`StillThere/0.1 (Android POI survey app)`). The
OpenStreetMap token is not sent to either: `OsmApi` adds it to its own requests only.

**BeaconDB** – `POST https://api.beacondb.net/v2/geosubmit`, `Content-Type: application/json`,
no key, no account (`core/survey/Geosubmit.kt`). The body is Mozilla's Ichnaea "geosubmit"
format, one item per scan:

```json
{"items":[{
  "timestamp": 1797340000000,
  "position": {"latitude": 48.8579123, "longitude": 2.3530456, "accuracy": 4.5,
               "altitude": 41.2, "speed": 1.25, "heading": 92.4, "age": 300, "source": "gps"},
  "cellTowers": [{"radioType": "lte", "mobileCountryCode": 208, "mobileNetworkCode": 1,
                  "locationAreaCode": 3001, "cellId": 12345678, "primaryScramblingCode": 301,
                  "signalStrength": -95, "timingAdvance": 4, "serving": 1, "age": 200}],
  "wifiAccessPoints": [{"macAddress": "a4:2b:b0:12:cd:ef", "ssid": "Bistro",
                        "frequency": 5180, "signalStrength": -61, "age": 900}]
}]}
```

`radioType` is `gsm`, `wcdma`, `lte` or `nr`. `locationAreaCode` also carries the tracking area
of LTE and NR, `primaryScramblingCode` also their physical cell id. `altitude`, `speed`,
`heading`, the code, the signal, the timing advance and the frequency are left out when
unknown. A scan here holds either cells or access points, so an item has one of the two lists.
The opt-out rule is applied once more when the body is written, and a scan with nothing left
is not sent. Answers (`BeaconDbAnswer`): 2xx is success (the server answers 200 with an empty
body), 400 means refused, 403, 429 and 5xx mean "later", anything else is a failure.

**OpenCelliD** – `POST https://opencellid.org/measure/uploadCsv`, `multipart/form-data` with
the parts `key` (the user's token), `appId` (`StillThere 0.1`) and `datafile` (a file named
`StillThere_measurements_<ms>.csv`, `text/csv; charset=UTF-8`). The file
(`core/survey/OpenCellIdCsv.kt`) has a header line and one line per cell:

```
lat,lon,mcc,mnc,sid,lac,tac,nid,cellid,bid,psc,pci,signal,ta,measured_at,rating,speed,direction,act,devn
48.857912,2.353046,208,1,,,3001,,12345678,,,301,-95,4,1797339999800,5,1.25,92,LTE,Google Pixel 10
```

| Column | Value |
|---|---|
| `lat`, `lon` | Six decimals |
| `lac` / `tac` | The area: `lac` for GSM and UMTS, `tac` for LTE and NR; the other stays empty |
| `psc` / `pci` | The code: `psc` for UMTS, `pci` for LTE and NR; none for GSM |
| `signal` | dBm |
| `ta` | Timing advance, GSM and LTE only |
| `measured_at` | When the modem measured the cell: the scan's time minus the cell's age, ms since 1970 |
| `rating` | Accuracy of the position in whole metres, at least 1 |
| `speed`, `direction` | m/s with two decimals; whole degrees 0–359; empty when unknown |
| `act` | `GSM`, `UMTS`, `LTE` or `NR` |
| `devn` | Manufacturer and model of the phone, at most 50 characters |
| `sid`, `nid`, `bid` | CDMA; always empty |

Numbers are written with Western digits and a point whatever the language of the phone
(`Locale.ROOT`). A value with a comma, a quote or a line break is put in quotes, its quotes
doubled. Answers (`OpenCellIdCsv.outcome`), in this order:

| Answer | Meaning |
|---|---|
| 200 with the body `0,OK` (case and surrounding space ignored) | Taken |
| 403 with a body that starts with `<` | A page of the proxy in front of the server: "later", not a refused token |
| 403 otherwise, 401, or the body `Err: Invalid token` (which can come with 200) | The token is refused: the cells wait, the settings say so in red |
| 5xx | "Later" |
| 400, or the body `Exceeded filesize limit` | Refused |
| anything else (also 200 with another body) | Failure, try again later |

OpenCelliD's data is published under CC BY-SA 4.0; what the user sends becomes part of it.

### A suggestion for those who use the app often

Android's limit on Wi-Fi scans can only be lifted in the developer options ("Wi-Fi scan
throttling"), which most people have never opened. So the app suggests it only to someone who
gains from it (`ThrottleHint.due`): Wi-Fi networks are being recorded, Android limits scans
right now, the app has been used on at least **3 days since the recording was last decided
on** (`decidedOnDay`, the `decided_day` of [the invitation](#the-invitation): no second
dialog right after a yes to the first, or after the switch was turned on in the settings),
and

- the suggestion was never shown and the app has been used on at least **3 different days**
  (`MIN_DAYS`), or
- it was shown before and the app has been used on **30 more days** since (`REMIND_AFTER_DAYS`).

Days are days of use, not days of the calendar: they are counted when the main screen comes to
the front (`UseDays`: one more when today is after the last day counted; a clock set back does
not count). When the dialog is answered – with either button – the count of that moment is
stored (`throttle_hint_day`), and the thirty days run from there. The reminder ends by itself
once the limit is off, or Wi-Fi networks are no longer recorded.

The dialog "Hear more Wi-Fi networks": "You use Still There often. Android lets an app look
for Wi-Fi networks only four times in two minutes, so on a walk it looks about every 40 metres
and misses networks in between." – "With the limit switched off, it looks every 10 seconds." –
then the steps, which depend on whether the developer options are already open
(`Settings.Global.DEVELOPMENT_SETTINGS_ENABLED`):

- open: "In Settings → System → Developer options, switch off “Wi-Fi scan throttling”. Nothing
  else there needs to change." Button **"Open the developer options"**
  (`ACTION_APPLICATION_DEVELOPMENT_SETTINGS`);
- not open: "1. Turn on the developer options: in Settings → About phone, tap “Build number”
  seven times." followed by the same as step 2. Button **"Open “About phone”"**
  (`ACTION_DEVICE_INFO_SETTINGS`).

**The button leads to the entry itself, not to the top of a long page.** The intent carries
the key of the entry twice, as Android's Settings app expects it: the string extra
`:settings:fragment_args_key`, and a bundle extra `:settings:show_fragment_args` holding the
same key under the same name. The key is `wifi_scan_throttling` on the developer options and
`build_number` on "About phone". Settings then scrolls to the entry and flashes it. The two
extras are not part of Android's public API; a phone whose settings do not know them opens the
page at its top, and if the page does not exist the general settings open. A direct way to
turn the developer options on does not exist: the seven taps are Android's.

"Not now" closes the dialog. It stays available in the settings dialog for as long as the
limit is on. When the user comes back with the limit off, scans simply come every 10 s.

### Differences from Network Survey

| | Network Survey | Still There | Why |
|---|---|---|---|
| What starts a scan | Timers (cells every 5 s, Wi-Fi every 15 s by default) | A satellite fix, after the phone has moved | No scans while standing still or without a position |
| Accuracy a position must have | 100 m | 50 m | Positions come from the satellites alone, where 50 m is already a bad fix |
| Distance between kept Wi-Fi scans | 35 m | 10 m | Access points reach a few dozen metres, and this app is used on foot |
| Position source | The app's location provider | GPS provider only, mock positions refused | See [What is recorded](#what-is-recorded) |
| BeaconDB body | One item per cell or access point | One item per scan, with everything heard in it | Smaller requests, and what was heard together stays together |
| OpenCelliD key | The user's, or a key shared by all its users | The user's only | A shared key belongs to the app it was issued to; without a token cells go to BeaconDB alone |
| Bluetooth, GNSS measurements, log files, MQTT, a map of the survey | Yes | No | Not asked for |
| Upload | A scheduled job (WorkManager), started by the user or automatically | By itself, when a scan is stored, at most every 5 minutes | There is no screen for it, and what waits can wait until the app is next open |

## Update check

The APK published on GitHub ([Releases on GitHub](#releases-on-github)) tells its user when a
newer release is there. Nothing else would: no store looks after an APK that was installed by
hand. The app from Google Play must not do this – Play updates what it installed, and forbids
an app to update itself in any other way – so the check exists only in the build for GitHub.
It points to the download and no more: the app fetches and installs nothing itself, and asks
for no permission to.

### Which build has it

| Build | Update check |
|---|---|
| A release with `-Pupdate.github=owner/name`: what the workflow builds, for the repository it runs in | In the build and switched on |
| Any other release, such as the bundle Android Studio makes for Google Play | Not in the build at all |
| A debug build with `-Pupdate.github=owner/name` | In the build and switched on, for trying it |
| Any other debug build | In the build but asleep: it never asks |

How this is done: the code is not in `app/src/main/` but in `app/src/updateCheck/java/`, in the
usual packages (`core/update/AppUpdate.kt`, `data/Updates.kt`, `ui/UpdateUi.kt`).
`app/build.gradle.kts` adds that folder to the debug build type always, so that Android Studio
and the unit tests see the code, and to the release build type only with `update.github`. A
release without it is compiled from `app/src/noUpdateCheck/java/` instead: a class `Updates` and
two composables, `UpdateHost` and `UpdateMenuLine`, with nothing in them. These three names are
all the rest of the app refers to (`AppContainer.updates`, one line in `MainActivity`, one in
the menu). The repository reaches the code as `BuildConfig.UPDATE_REPO`, which is empty in a
build that does not check.

`update.github` is read from the Gradle command line only (`-P`). It is deliberately not read
from `local.properties`, because the bundle for Google Play is built on the same machine with
the same file, and it must not be written into `gradle.properties` either.

Checked on 2026-12-25 by building both. The bundle of a plain `./gradlew bundleRelease` contains
neither the address `api.github.com`, nor the classes `AppUpdate` and `UpdateMemory`, nor the
texts below; what it has of the check are the three empty stand-ins and the empty constant. The
APK of `./gradlew assembleRelease -Pupdate.github=tbo47/stillthere` contains all of it. To
repeat the check on a bundle:

```sh
unzip -p app-release.aab 'base/dex/*' | grep -a -c api.github.com   # must print 0
```

### When GitHub is asked

Whenever the app comes on screen, unless the [GPS gate](#the-gps-gate) is showing, and only if
GitHub's last answer is a day old (`AppUpdate.CHECK_EVERY_MS`, 24 hours) or there has never
been one (`AppUpdate.due`):

- The day counts from an answer, whatever it says: "not found" and a refusal are answers too.
- Without a connection, or after 15 seconds of waiting, there was no answer, and the app asks
  again the next time it comes on screen.
- An answer dated in the future, because the clock was changed, does not stop the questions.

The request is `GET https://api.github.com/repos/<owner>/<name>/releases/latest` with the header
`Accept: application/vnd.github+json` and the app's usual User-Agent, without login or token.
GitHub allows 60 such requests an hour from one IP address. "Latest" leaves out drafts and
pre-releases.

### What the answer means

`AppUpdate.parse` reads four things from the JSON object GitHub sends:

| Field | Used for |
|---|---|
| `tag_name` | The version: the tag without a `v` in front |
| `draft`, `prerelease` | With either of them true there is nothing to offer |
| `assets[]` with `name`, `browser_download_url`, `size` | The first file whose name ends in `.apk`: its address is the download, its size is shown |
| `html_url` | The page of the release: the download when it has no such file |

Only addresses that begin with `https://github.com/` are taken; a release with neither a file
nor a page of that kind is not offered. Nor is anything offered when the answer is not JSON, is
not an object, or has no tag.

Which version is later (`AppUpdate.isNewer`): both are numbers with dots between them, with or
without a `v` in front, and are compared number by number from the left, a missing number
counting as 0. So `0.10` is later than `0.9`, `0.3.1` is later than `0.3`, and `1.0` is the same
as `1`. A version with anything else in it (`0.4-beta`) is never later than another, and
nothing is later than an installed version of that kind.

### What is kept

In the SharedPreferences file `update`: `answered_at` (milliseconds since 1970) and, for a newer
release, `version`, `url` and `bytes` (0 when the size is unknown). An answer that is understood
replaces these three, or removes them when the latest release is not newer; an HTTP error leaves
them as they are. They count only while the stored version is later than the app's own, so the
notice is gone as soon as the update is installed, without another question.

### The notice

- **A dialog** right after an answer that told of a newer release: at most once a day, and
  again every day until the app is updated. Title "Version 0.4 is available". Text: 'You have
  version 0.3. "Download" fetches the new one from GitHub in your browser (107 MB). Open the
  file once it is there to install it over this one: your changes and settings are kept.' and,
  as a second paragraph, 'Not now? The download stays in the menu, under "About".' The size is
  that of the APK, written the way the system writes file sizes
  (`Formatter.formatShortFileSize`); without one the brackets are left out too. Buttons "Later"
  and "Download"; a tap beside the dialog is "Later". The offer survives turning the phone.
- **A line in the menu** above the version, under "About", for as long as a newer release is
  known: "Version 0.4 is available" and a text button "Download".

"Download" hands the address to the browser (`ACTION_VIEW`), which downloads the APK. The user
opens it there, and Android asks whether to update the app. Without a browser nothing happens.

Not there: a switch that turns the check off, the notes of the release, and a download inside
the app.

`PRIVACY.md` names GitHub among the services the app talks to, for this build only.

## Tests

`./gradlew testDebugUnitTest` runs 496 JVM tests in `app/src/test/` and `app/src/testDebug/`; no
device is needed. The second folder holds the tests of the [update check](#update-check),
whose code a release without the check does not have.
`NsiTest` reads the two brand files the build has just made (Gradle passes their folder as the
system property `nsi.assets`), so it has to be started through Gradle, as Android Studio does.

| File | Covers |
|---|---|
| `core/osm/PoiRulesTest.kt` | POI rules, main key, closed/open toggle, marking as gone, check dates (each of the three limits to the day, the end of a month, structures, the stored choice), which POIs are pointed out as long untouched (the limit to the day, the rounding of years, the user's own tick, no timestamp), labels and the tags with a wording of their own, what the map writes beside a marker and where a long name is cut, the names of social facilities, which beauty salon is a nail salon, tag differences, changeset comment (also for added and moved POIs and for another kind of place); a new node and its ids, what can be moved, where a moved POI is, comparing and rounding positions |
| `core/icons/PoiIconsTest.kt` | [POI icons](#poi-icons). With a small file written into the test: the value before the key alone, only the main tag, only the first of several values, a closed POI, a rule with further tags, a tag asked to be there or to be missing, the first of equal rules; an icon read with its defaults, a missing and an unreadable one. With the asset itself (read from `src/main/assets/`): the icons of common POIs, CoMaps' other taggings and replaced tags, every icon drawable (filled or stroked, starting with `M`, inside the disc's frame), every rule naming an icon that is there |
| `core/osm/EditMergeTest.kt` | A pending edit on another version of its object: different tags, the same change, conflicts with changed and removed tags, both answers and what comes after them, a conflict that outlives another version or ends by itself, check dates, open and closed as one tag, name, brand and main tag as one question, saving on an old copy, a tick during a conflict, removals and moves |
| `core/osm/ObsoleteTagsTest.kt` | Which names are completely different and which are corrected, shortened or extended; which tags are suspected, which stay (premises, changed by the user, said by the new brand, an address under `contact:`, the start date of a building); after a change of type: what fits the old one only, keys named after it, the name only when asked |
| `core/osm/HouseNumberTest.kt` | [House numbers](#house-numbers): a number as written, a list as its first and last, nothing for an empty value, a long text cut; a download as Paris has it (nodes without a street): what is kept, where the numbers stand, none from a POI or from an object without a position; every address once: door, building and ticket machine, node before way and the lower id, another number or street, no street at all, the same address far away, `addr:place` |
| `core/osm/AutoDownloadTest.kt` | When a place without fresh data is downloaded unasked: not while busy or before login, the position while following the device, the zoom while browsing, the 200 m around a failed download |
| `core/osm/UploadReminderTest.kt` | When uploading is suggested: 50 and 51 pending edits, two hours to the millisecond, nothing pending, a clock that was set back |
| `core/types/PoiTypesTest.kt` | Every listed type gives an object the app lists, with its own key as main key and the label the rest of the app shows; no type twice; the common choices; the tags that go with a type; the types for elderly people and what their shared main tag stands for; the nail salon, its English and French search words, and the plain beauty salon beside it; search by label, value and synonym, its ranking, accents and punctuation, the limit; which typed tags are accepted and which are not |
| `core/types/TypeChangeTest.kt` | Exchanging the type: what else stays, the tags that go with the old type, a closed place, a second kind of place, the old type again; what counts as another type and what does not |
| `core/hours/OpeningHoursTest.kt` | Parsing, formatting, round trips, raw rules, closing time, suggested days; a rule for a day of the year read and written (two digits, loose spelling, `Th[4]`), the forms that stay as written, days of the year written last, `24/7` only as the whole value, the date a day falls on in a year |
| `core/hours/HolidayDaysTest.kt` | [Days of the year](#days-of-the-year): the first and the last day each one is offered, the days of France and of the United States, Thanksgiving in two years, a day with a rule not offered again |
| `core/hours/DayNamesTest.kt` | Day names of each language into `Mo`…`Su`, dots and accents, English left alone, the same abbreviation read in the language of the text, the cleaned value parsing |
| `core/hours/SignHoursTest.kt` | [From a photo](#from-a-photo): the two values from the field; every spelling of a time, the 12-hour clock with one "am" or "pm" for both ends, midnight as closing time; what joins the ranges of a day; times without days continuing the rule before; words for several days, `24h/24` and `7j/7`; the words between days and times in each language; several rules without a `;` and when they keep their comma; valid values coming back unchanged; parts not understood kept as written; repairing twice; empty values |
| `core/ai/SignNameTest.kt` | [A name read in capitals](#a-name-read-in-capitals): which names count as being in capitals and which are left alone; capitals and small letters in the Latin, Cyrillic and Greek alphabets, what stands between the words; link words in six languages, articles inside a phrase and at the start of the name proper; words with an apostrophe; the typographic apostrophe, the accents, `à` and `Thé` in France and none of them elsewhere; acronyms, Roman numerals, numbers and abbreviations; the answer of the brand index; the letter I in Turkey; that every word of the French list has an accent to bring back |
| `core/cuisine/CuisineTest.kt` | Where the chooser applies, reading and writing the tag, toggling, labels, hand-typed values, suggestions per kind of place and country, search ranking and synonyms; every value in the suggestion lists and the country map is checked to be a listed value |
| `core/links/LinksTest.kt` | What a code holds (forms of an address, tracking parameters – those removed, those kept on purpose, the number of names – a link copied from an Instagram profile, Wi-Fi and other content), what a pasted text holds (the address alone, among other words, what closes a sentence, a bracket of the address's own, texts without an address), a pasted Instagram link, website or menu, every social network with pages that are not profiles, forwarders, redirects within a site, the move to `https`, which key, listing and display, opening a stored value, the length limit |
| `core/osm/OsmXmlTest.kt` | XML parsing (positions of ways and relations, which objects are members), XML writing and escaping, boxes, a box grown around its middle, and when a list cut off at some distance still holds all of a view |
| `core/sheet/PoiSheetTest.kt` | The sheet of the selected POI: its stop for every state of the app, out of sight while a position is chosen; pulling the preview up, pushing it away, pushing the editor down and out of sight; unsaved changes, also of a new POI; the stop the app itself sends it to; a sheet left somewhere with nothing to show |
| `core/nsi/NsiTest.kt` | Region lookup, filtering by location, search ranking and applying, against the brand files of the build (Paris and Austin), and one real brand recognised by its name. The data changes daily, so the test only names large brands that have been in NSI for years – Carrefour City, Crédit Agricole, Picard, Au Bureau, H-E-B; if one of them is renamed upstream the test has to follow. Also three of them read in capitals and given their spelling |
| `core/nsi/BrandMatchTest.kt` | Recognising a brand and completing its tags, against a small index of invented brands written into the test: whole name only, spelling as a separate choice, what is kept and what is brought in line, preserved keys, an object that names the brand already (also one of two namesakes), an object that names another brand – what is replaced and removed, the old brand's name when the index knows it, an operator id, preserved keys – a ruled-out brand and how a refusal is written, other and related kinds of place, closed premises, two brands of one name, an entry without id, a brand not present here, recognition by `brand` and by `operator`, cash machines, the operator of a brand; and, against a second small index, how a brand writes a name read in capitals: its own spelling when only case, accents and apostrophe differ, by its operator, the name as read for an acronym with dots or for two spellings, nothing for other punctuation, an extra name to match on, an unknown name or a brand not present here |
| `data/OsmApiTest.kt` | The HTTP client against a local fake server: request paths, headers and bodies of download, upload, creation and `DELETE`, the question whether a way uses a node, the split on "too many nodes", how 401 / 409 / 410 are understood |
| `data/UploaderTest.kt` | A whole upload against a fake server and an in-memory store: a tag edit, a newer version that is merged, a tag both have changed, an edit that waits for an answer (among others and alone), an edit the server already has, one refused object among others, a refused login; deleting a node, marking a way and a member node as gone (never `DELETE`), the fallback after 412, a removal that is dropped after 409 on either path, an object already deleted, nothing pending; a new POI created and stored under the server's id, a refused creation (also with 404) that stays pending; a move with and without tag changes, a node that turns out to be part of a way (with tag changes and alone), a node known to be a member, a move redone after a conflict, a move the server already has, a moved node that is gone |
| `core/survey/SurveyRulesTest.kt` | Which fix may give a scan its position (accuracy, age, 0/0); which cells are kept, per radio, with the numbers Android uses for "unknown", optional values out of range, age, doubles; which access points are kept (hidden, `_nomap`, `_optout`, address forms, age); when a scan is due and kept (distance, interval, the throttled interval); counting days of use, when the suggestion is first due and when it returns (thirty days of use after each showing, never while the limit is off, not within three days of the decision about the recording); when the invitation is first due, when it returns, and that nobody who records gets it; the stored JSON read back, with unreadable entries |
| `data/GpsNeedTest.kt` | What the [GPS gate](#the-gps-gate) asks for, and in which order |
| `core/survey/SurveyFormatsTest.kt` | The BeaconDB body, field by field (position with and without the optional values, cells of each radio, a 5G cell id beyond 32 bits, access points, names with quotes and accents, an opted-out network that got into the queue), and BeaconDB's answers; the OpenCelliD file line by line for GSM, UMTS, LTE and NR, the number of fields, empty optional values, the device name cut and quoted, and every answer of OpenCelliD's upload address |
| `data/survey/SurveyUploaderTest.kt` | Whole uploads against a fake server that plays both databases, with an in-memory queue: no token, a token (the multipart parts), batches of 100, BeaconDB down while OpenCelliD works and the next run, a refused token and its correction, a token removed, a refused batch that does not block, no connection, a failing server asked once only, scans with nothing sendable, an empty queue |
| `ui/SurveyStatusLinesTest.kt` | The defaults of the survey (nothing recorded, any connection, no token), the pause, both answers to the invitation, a switch in the settings as an answer, the three cases of an install that was asked at its first start, the line in the menu, and the status lines of the "Cell towers and Wi-Fi" dialog: nothing before anything was recorded, the networks of the day, what waits and what was sent, waiting for Wi-Fi with "Wi-Fi only", a refused token as a problem, an emulator |
| `ui/EditorSessionTest.kt` | The question about the previous business's tags from typing to answer: removing the ticked ones, keeping all, the old name typed back, another name of the same brand, a picked brand, a new name saved earlier. The same after a change of type, by the chooser and by hand: another business, a correction, a new name after it, a confirmed name, no name, a closed place, a brand with and without something to overwrite, a wrong pick taken back, the cuisine chips, a POI that is being added |
| `data/ai/ClaudeClientTest.kt` | Against a local fake server: the request that sends a photo and its answer, an error as Anthropic words it; the key check – its path and headers, 401 and 403 as a refusal, 429 and 529 as no answer, no connection, text that cannot be a key not being sent |
| `data/QrDecoderTest.kt` | Generated pictures: a code anywhere in the frame, turned, with a long address with accents, light on dark, at low contrast; a picture without a code |
| `data/LinkResolverTest.kt` | Against a local fake server: `HEAD` only, the chain in order with relative and absolute `Location`, a circle, the limit of 4, targets that are no web address, errors, an unreachable server; and `https` first for a plain `http` address (asked once, fallback, redirect to `http`, explicit port) |
| `core/update/AppUpdateTest.kt` (in `app/src/testDebug/`) | The update check's rules: once a day to the millisecond, an answer from the future, which version is later (with and without `v`, `0.10` and `0.9`, more numbers, versions that are not numbers), a newer release with its APK and size, the same and an older one, drafts and pre-releases, a release without APK, addresses outside GitHub, answers that are not understood |
| `data/UpdatesTest.kt` (in `app/src/testDebug/`) | The update check against a fake GitHub with an in-memory store: the request, the offer and what is kept, the offer once seen, no second question within a day and the next one a day later, the release the app already is, no connection, a refusal, a repository without releases, what is known at the next start and after the update, a build without repository |

These tests are the specification for a port: the same inputs must give the same outputs.

## What has been verified

On an emulator running Android API level 37, with live OpenStreetMap data around the BHV in Paris:

(Where an entry mentions tiles or the list, it was checked before the list of POIs below the map
was removed. Where one mentions the quick menu, numbered markers, the cross or the centre
lines, it was checked before 2026-12-26, when the sheet took their place: what is said there
about opening by itself, closing with a gesture, number 13 and the lines no longer exists. What
the preview shows and what its buttons do is unchanged. The checks of the sheet are under
"The sheet, the pin and the markers without numbers" below.)

- download, markers, a closed POI shown greyed out;
- the quick menu: opening it, moving it to another marker, "Still here" (button and marker turn
  green, the upload badge counts up) and taking that back, "Still closed" for a closed POI,
  opening the editor (then a button, since 2026-12-16 a tap or swipe on the card) and the menu still there after it;
  a long press on the name putting it on the clipboard (2026-12-17; Android's clipboard preview
  showed "Le Drapeau") while a short tap on it still opens the editor; closing it with a tap beside the markers, with
  system back and by walking away; staying open as number 13 after a walk of 35 m; its yellow
  border; the message with "Undo" above it after removing a POI; in the dark theme, with the
  font at 130 %, and in landscape;
- the quick menu closing with a drag (gone while the finger is still down), a two-finger pinch (gone
  while both fingers are down), a double tap, the mouse wheel, "my location", and a drag during
  the animation that follows the device; staying open after a walk of 10 m and after switching to
  aerial imagery;
- the quick menu opening for the POI under the cross: about 0.4 s after the finger lifts, also after a
  pinch at zoom 16.4 and 18.6; not during a fling, or in the placing mode (checked when a marker
  had to cover the cross); since then, a drag that leaves no marker under the cross opens the
  nearest POI, marker 1; not when the device walks to the POI, trembles there, or is
  centred with "my location", while a tap on that same marker does open it; staying closed after a
  tap beside the markers;
- the status line: "Downloading…", the red line and a tap on it, "No POIs within 100 m.";
- the suggestion to upload, with pending edits written into the database by hand: not with 50
  fresh ones, but with 51; not with the oldest at 1 h 59 min, then by itself when the two hours
  were over, with the app left alone; with a single edit; before the line about old data, which
  shows instead in the placing mode; a tap opens the upload dialog. That "Upload" also sends the
  survey's scans is known from the code only: an emulator never sends any;
- the placing mode with its panel below the map: the pin exactly on the POI that is to be moved,
  "Cancel" back to the editor; the panel with the font at 130 %;
- turning the phone after dragging the map: the map stays where it was;
- the update button: in a database changed by hand, an invented POI and a wrong name inside the
  box were gone after a tap, an invented POI outside it was still there; without a connection
  "Download failed: no internet connection" and nothing lost; the button turning into the upload
  button with the first check and back when that was discarded; a tap on a marker during the
  download ignored, and opening the editor after it;
- the editor: opening an existing value as rows, the three opening-hours dialogs, name
  suggestions ("five gu" → Five Guys), the replace confirmation, saving, the discard question,
  the tag dialog, "It has closed down";
- the upload dialog with its list of changes and undoing one of them; the menu dialog;
- switching to aerial imagery; dragging the map turns tracking off and the list follows the map;
- the centre lines: over the street map and over aerial imagery, meeting at the blue dot while
  tracking, the POI dragged to the centre becoming number 1 with its marker clear of the lines,
  the empty circle over open water, gone in the placing mode and back after "Cancel";
- cuisine: the chips of a fast-food place and of two restaurants ("French" first in Paris),
  selecting and deselecting, the full list, search ("chi"), adding a value that is not in the
  list ("savoyard"), the resulting tag `cuisine=crepe;burger;savoyard`;
- removing: both dialog texts (a node, a hotel drawn as a building), the POI leaving list and
  map, Undo in the snackbar – also for a POI that had a pending check, which came back with it –
  the rows "Delete" and "Mark as gone…" in the upload dialog with the proposed comment, and
  undoing from there;
- upgrading a version-1 database that held a pending edit: the edit was kept;
- QR codes, shown to the emulator's camera as a poster in its virtual room: the permission
  question, the screen after refusing it, the live picture; a menu link read at a restaurant
  (tracking parameter gone, "Menu" pre-selected, row and tag added, "Save"), the same code again
  ("The POI already has this link."), "This replaces …" with "Replace"; an `http://` short
  address that forwards to another site (`http://osm.org/`), "Use the link in the code instead";
  an Instagram address; the same menu link at an optician ("Added as Website", no choice); a
  Wi-Fi code; removing a link with its cross;
- pasting a link (2026-12-27), with the clipboard set through the emulator's gRPC call
  `setClipboard`: the button beside "Scan QR code"; an Instagram address with `igsh` at a
  restaurant ("Added as Instagram", `contact:instagram`, the account name alone, the row added,
  "Save" on the bottom button); the same address inside a sentence ("The POI already has this
  link."); another account in brackets with a full stop ("This replaces le_troquet.",
  "Replace", the row changed); a menu link with two tracking parameters (both gone, "Website"
  and "Menu" offered); a TikTok address; `http://osm.org/`, which forwards to another site
  ("You pasted osm.org, which only forwards to this address.", then "Use the pasted link
  instead"); words without an address ("No link to paste"); a tap while the keyboard was up for
  the name (keyboard gone, dialog shown). Not seen: "Skip" on a pasted link – the check was
  over before the tap arrived, also on a slowed network – and Android's own note about the
  paste. Not tried on a phone, and with no text copied in another app;
- the "QR" button of the preview (2026-12-27), on a read-only copy of the emulator at the BHV,
  with codes shown to its camera as posters: the preview of a fast-food place with "Still
  here", "QR" and "AI" and no "Edit"; a tap on the name opened the editor as before; "QR"
  opened the scanner over the map, with the editor closed; an address with a tracking parameter
  ("Add this link?", the parameter gone, "Website" and "Menu"), "Cancel" (the preview again, no
  pending edit in the database); the same code and "Add": "Website added to Crêperie Elo",
  "Checked", the pencil, a 1 on the upload button, a green disc in the pin, `website` and
  `check_date` in the `edit` table; the same code a third time ("The POI already has this
  link."), "Menu" chosen, "Add" ("Menu added to Crêperie Elo", `website:menu` beside the
  first); the cross and the system's back in the scanner (the preview again, nothing changed);
  a Wi-Fi code ("No link in this QR code"), then "Scan again", which read the next poster;
  another address ("This replaces example.org.", "Replace", "Website of Crêperie Elo
  replaced"); the editor then listed both links, and its own "QR" button still put a link into
  the form only ("Save" on the bottom button, nothing stored, "Discard changes?" on leaving);
  the phone held sideways, with the three buttons to the right of the text. Not tried: a POI
  with an open conflict, an upload running, a POI the user added, the camera question asked
  from the preview (the camera was allowed already), "Skip", a screen reader, a real phone;
- adding: the "+" button and a long press, the pin and its panel, the list following the pin,
  "Zoom in to place it precisely." with "Next" disabled, the pin outside the downloaded area
  ("Download this area" in place of "Next"), system back at every step; the type chooser with
  its common list, a synonym ("barber"), brands ("carref"), a typed tag (`shop=vacant`); the
  editor of a new bakery and of a new restaurant (cuisine chips with "French" first), "Add POI",
  the new POI in list and map with a green, disabled check mark, "New" in the upload dialog with
  the comment "Added 1 POI; …"; moving it before the upload; discarding it from the editor,
  from the upload dialog, and before it was ever stored;
- moving: "Move…" on a node, the distance in the panel, "Move here", the editor back at its
  scroll position with "Moved 5.1 m …", "Put back", "Move again…", "Save", the marker and the
  tile at the new place, "Moved 5.1 m" in the upload dialog with the comment "…; moved 1 POI";
  the warning beyond 100 m; "my location" taking the pin to the device once; the explanation in
  place of the button for a hotel drawn as a building; un-checking and re-checking the tile of a
  moved POI (the move stays); removing a moved POI and Undo (the move comes back);
- upgrading a version-2 database that held a pending edit: the edit was kept;
- removing the downloaded data and downloading the area again with a new POI, a pending move
  and a pending check: all three were kept.

Long untouched POIs, in the same downloaded area (41 of its 2131 POIs were last edited before
2021-12-16): the yellow border on the tile of a café last edited in July 2021 and on no tile
around it, in the light and in the dark theme; "Not edited for 5 years" at the top of its
editor; the border gone after ticking the tile and back after taking the tick away. The yellow
ring on the markers of the same POIs as the tiles with a border and on no other, over the
street map and over aerial imagery, with one and with two digits; gone (the marker plain
green) after ticking the tile and back after taking the tick away.

A brand the tags do not name, with two shops of the downloaded area: "APC" – the box with
`brand=A.P.C.`, `brand:wikidata=Q546542` and the spelling choice; ticked and accepted, the name
becomes "A.P.C.", the box goes and the tags are in the list; refused, `not:brand:wikidata`
appears instead. "master poulet", a fast-food place drawn as a building – five missing tags,
accepted with the spelling and saved: the pending edit holds exactly those tags plus the check
date, the upload dialog lists them under the comment "Updated 1 POI (name, brand,
brand:wikidata, cuisine, ...)", and discarding it there restores the POI. Typing "bagelstein"
over a name: the list of brands while typing, and after "Done" on the keyboard the box.
Replacing: "Regus", a coworking space tagged `brand:wikidata=Q761072` where the list has
Q130240418 – the box with the one line and "Replace brand…", the dialog, "Cancel" (nothing
changed), "Replace" (the id changed, the box gone, the button "Save"). The wording of the box
and the dialog for an id the list does not know was changed after that run and has not been
looked at on a device since.

The login screen (gone since 2026-12-17) and the automatic download, on the emulator (started
read-only, so nothing of this stayed on it):

- a build without a client id opens on the login screen with the setup instructions; the
  location permission is asked for only after "Look around without logging in";
- the position set to a place without data: "Downloading…" at once, the red line never, then
  the list (1721 POIs around the Place de la Bastille);
- with the network switched off: "Download failed: no internet connection" once, then the red
  line and the button; nothing was asked again when the network came back, nor 100 m further
  on; 260 m from the failure the download started by itself;
- "Remove downloaded data": the red line stays, and a tap on it downloads;
- the map moved by hand: at zoom 14.6 over a place without data nothing is fetched and the red
  line shows; at zoom 17.6 the download starts when the finger lets go;
- a build with a made-up client id for the sandbox (`osm.server=dev`): the two buttons; "Log
  in to OpenStreetMap" opens the sandbox's login form and "Create an account" its sign-up form
  in a browser tab; a redirect carrying `error=access_denied`, and one whose `state` is not the
  app's, each leave the screen as it is and show their message;
- with a name and a token written into the app's preferences by hand: the app opens on the
  map, fetches the data of the place, and the menu shows the name; "Log out" closes the menu
  and brings the login screen back, and nothing is downloaded behind it;
- with a POI open in the editor and the position set to a place without data: nothing is
  fetched; "Downloading…" the moment the editor is closed.

Without a login screen (2026-12-17), on the emulator (read-only), with the app's data cleared
and the build's real client id: the app opens on the map with the explanation of the survey;
the data of the place is downloaded without an account; the menu shows "Not logged in…" with
"Log in" and "Create an account"; after confirming a POI the upload button shows 1 and its dialog
the login offer above the comment and the edit, with "Upload" disabled; "Log in" opens the
browser, and Back returns to the dialog with the comment and the edit still there.

Not tried on a device: a login that succeeds, with the dialog showing the name by itself. The mouse wheel of the emulator zooms the map without counting as a gesture of the user
(see [Map](#map)), so zooming in with it over a place without data fetches nothing until the
map is touched.

The brand data of the build, on the development Mac (Python 3.9):

- the reworked script gives, line for line, what the previous version gave for the same
  checkout, from the folder and from the zip of the same commit;
- a first build downloads both files and converts them (4 s in all); the next build sends two
  requests, gets `304` twice, converts nothing and repackages nothing (1 s); the APK contains
  `assets/nsi.jsonl` and `assets/regions.jsonl`; the release variant gets them too;
- with the servers unreachable the build warns and uses the earlier files; with no earlier
  files it fails with the reason; `--offline` sends nothing;
- `nsi.source` with a checkout, with a path that does not exist, and with a zip that was cut
  short; `nsi.python` naming a program that does not exist: each fails or works as described;
- the 160 tests pass against the downloaded data, and on the emulator the name field of a
  restaurant still offers a brand ("big fern" → Big Fernand).

Not tried: a build started from Android Studio itself (the builds above ran in a terminal with
Android Studio's JDK), Windows or Linux, and the day NSI changes its layout.

The survey while the app is on screen only (2026-12-17), on the emulator (API level 37, read-only,
position set with `adb emu geo fix`, state read with `dumpsys` and by copying `survey.db` and the
preferences):

- the installed app asks for neither the foreground-service permissions nor notifications, has no
  service running, and goes from the explanation (all of it on one screen) straight to the map;
- a walk of 12 steps of 22 m, one every 3 s: 7 cell scans and 2 Wi-Fi scans; Home, and all three
  position requests are gone the moment the app leaves the screen; 10 more steps store nothing;
  back in the app, recording goes on;
- five times Home and back on one spot: no cell scan, and one Wi-Fi scan, which had been due;
- the button: paused, with the message and the struck-through icon, 8 steps store nothing, also
  after Home and back; the settings say so in red; ending and opening the app ends the pause;
- both switches off: the button is gone; on again: it is back, still paused;
- turned sideways and back, recording stays on; with the phone's location off nothing is stored,
  and recording goes on when it is back;
- preferences as the previous version stored them, with its background GPS switched off: every
  other setting is kept, and recording is on.

The background GPS and the survey as they were until 2026-12-17, with a foreground service that
no longer exists. What these lists say about scans, the queue, the settings and the suggestion
still holds. On the emulator (API level 37, position set with `adb emu geo fix`, state read with
`dumpsys` and by copying `survey.db` and the preferences):

- the explanation at the first start, all of it on one screen (in its first version, whose
  buttons were "Record and send" and "Not now"); "Record and send" switches both
  recordings on, the notification permission is asked for, the service runs as a foreground
  service of the type location with its notification and the action "Stop";
- the location request: high accuracy, 1 s, held by the app on the GPS and the fused provider;
- the corner button: off (service gone, `background` false, the screen still gets positions)
  and on again, with the icon, the description and the message changing;
- a walk of 200 m in steps of 15 m every 3 s: a cell scan every 44 m, a Wi-Fi scan every 31 to
  34 s (the emulator limits scans), each with the position of the moment; nothing while the
  position does not change, apart from one scan of each kind each time the service starts;
- the settings dialog: the token typed and stored on "Done", the Wi-Fi switch off (the yellow
  box goes, the note of the cell switch follows the token), the emulator's status line;
- with the app off screen: the service stays, the GPS stays requested, cell scans keep coming
  along a second walk and – Wi-Fi being switched off – no Wi-Fi scans; the notification text
  follows the switches;
- "Stop" in the notification: service and notification gone, no location request left,
  `background` false; bringing the app back to the front afterwards does not start it again
  (since 2026-12-16 a new start of the app does);
- the third day of use (the counter written into the preferences by hand): the suggestion
  appears, its button opens "About phone", and it does not come back that day;
- **nothing left the emulator**: every row of the queue still had `beacondb = 0` and
  `opencellid = 0`, and `sent` stayed 0.

After recording became the default, with "Wi-Fi only" and the returning suggestion (the same
day, on a fresh read-only emulator):

- the explanation in its second wording, on one screen; "OK" leaves both switches on, and a walk
  right after it stores cell and Wi-Fi scans without anything else being set;
- the explanation as a question: on one screen upright; in landscape the text scrolls and the
  switch stays in view; before the answer no service runs; Back does not close it; the switch,
  once off, is still off after turning the phone; "Continue" with the switch off stores both
  recordings as off, the service runs, and a walk stores no scan; with the switch on the same
  walk stores 9; after a restart it is not asked again;
- "Over Wi-Fi only": with the switch on and the emulator's Wi-Fi turned off (`svc wifi
  disable`, the mobile network becomes the default) the line "The phone is not on Wi-Fi: they
  wait until it is." appears while the dialog is open, and goes when Wi-Fi is back;
- the suggestion with the counters written into the preferences: shown on the 3rd day of use,
  not on the 32nd after a showing on the 3rd, shown again on the 33rd, and the day stored
  with either button;
- its button: with the developer options off it opens "About phone" scrolled to "Build
  number", which is highlighted; with them on, the developer options scrolled to a
  highlighted "Wi-Fi scan throttling". With that switch off the suggestion stays away, the
  yellow box leaves the settings, and Wi-Fi scans are stored 10 s apart.

[The networks of the day](#the-networks-of-the-day), on a fresh read-only emulator, when the
number stood in the notification and the service listened for midnight:

- a `survey.db` of version 1 with a waiting scan is upgraded and keeps the scan;
- the emulator's one network counts once however often it is heard; with 128 addresses written
  into the table the notification says 129, folded up and opened up, also after a restart;
- the clock run past midnight (`cmd alarm set-time`) with the app off screen: 0 a moment later
  and the table empty; with the screen off and the phone in deep idle the number changes when
  the phone wakes up; the next scan makes it 1;
- time zones (`cmd alarm set-timezone`): unchanged where it is the same date, 0 where it is not;
- "Stop" still ends the service and removes the notification.

What "Wi-Fi only" keeps back could not be seen there, an emulator never sending anything: that
the gate holds is known from the status line and from reading the code, not from a request
that was not made.

Against the real servers, from the development Mac and not from the app: an empty
`{"items":[]}` sent to BeaconDB's address with the app's User-Agent is answered 200 with an
empty body, and OpenCelliD's upload address answers without a redirect. The structure BeaconDB
reads was compared with its server source (`src/submission/`), the OpenCelliD columns with its
documentation and with Network Survey.

A completely different name: a McDonald's renamed "Chez Lila" – no box while typing, nine tags
after leaving the field, address, takeaway and wheelchair tags not among them; `cuisine`
unticked, "Save" without an answer brought the dialog, and the stored edit removed the other
eight. "La Renommée" extended to "La Renommée Paris" – no box; then "Pizza Hut" picked from the
list – six tags offered, the new brand's and the `contact:` address not among them; back from the
dialog to the editor, and "Remove 6 tags" in the box. Nothing was uploaded.

Another kind of place, on the emulator with downloaded POIs of central Paris: the restaurant "La
Perla" made a supermarket – ten tags offered, level, wheelchair and toilets tags not among them;
all removed, then "Change…" again and the brand "Carrefour City" – convenience store with name and
brand, the removed tags stayed away; the stored edit, the changeset comment, and no question when
the POI was opened again. A pharmacy made an optician and saved without an answer – the dialog,
"Keep all", and an edit that only changes `amenity`, `healthcare` and `shop`. A closed restaurant
without a name made a bakery – open, no box. Back from the chooser. A POI being added: restaurant
with "Italian" ticked → supermarket → the brand "Five Guys", with its question about the cuisine.
Nothing was uploaded.

**Not yet verified: the survey on a real phone, and a real upload.** An emulator has one
invented cell and one invented network and never sends, so everything about real radios is
untried: several cells and SIMs, neighbouring cells without identity, 5G on a real modem, a
street full of access points, how many scans a walk produces, the battery it costs, and whether BeaconDB and OpenCelliD
(with a real token) take what the app sends. The requests themselves are covered by
`SurveyFormatsTest` and `SurveyUploaderTest` against a fake server. Also untried: "Wi-Fi only"
holding back a real upload on mobile data and letting it go at home, a hotspot or a VPN, and
the jump to the highlighted entry on a phone that is not a Pixel (Samsung and others ship
their own Settings app).

What somebody else does to the same POI, on the emulator (a read-only copy) against the live
server. Nobody else had to change anything: the stored copies of a few POIs were made to look
one version old, with other values, so that the server really had something newer. Nothing was
uploaded.

- a version-3 database with 3,487 POIs and a pending edit was upgraded, the edit getting its
  `base`;
- a tick on a POI whose stored copy was old: the newer version was underneath it seconds later,
  without a word. A tick on an object that does not exist: the message, and the POI was gone. A
  tick with other opening hours waiting: the conflict, as a message, in the quick menu and in
  the upload dialog, whose proposed comment left that POI out;
- "Take theirs" from the upload dialog and "Keep mine" on the way to the editor, which then
  opened; closing the question without an answer left the edit as it was;
- "Delete permanently…" on an old copy: the removal was dropped and the current version was back;
- a tick without a connection was stored, without a message;
- the app started on data four days old: renewed without a tap, with the conflict found by the
  download, the deleted object reported, and the age of the waiting edit unchanged;
- the editor opened during a (slowed) download that then brought a new phone number for that
  POI: saving kept the new number.

Not tried on a device: a conflict that only the upload finds (covered by `UploaderTest`), and the
answer of a comparison arriving while its POI is open in the editor.

[The GPS gate](#the-gps-gate), on a read-only emulator (API level 37, 2026-12-17), starting with no
permission and the location switched off:

- "Don't allow", then "Allow" in the dialog: Android asks again; "Approximate": the dialog says
  so, and "Allow" opens Android's question about changing to precise; after that the dialog asks
  for the switch;
- "Open the settings" opens Android's location page; Back without switching it on, a tap beside
  the dialog, and leaving and reopening the app all end at the dialog again; with the switch on,
  Back leads to the app, the explanation of the survey comes next, and the position is
  right;
- the location switched off with a changed name in the editor: the dialog comes at once, also
  after turning the phone; with the location back on the dialog goes without a tap and the
  changed name is still there;
- the permission refused twice: the next "Allow" changes the dialog to the way through the
  app's settings, and so does a new start of the app; allowing it there and going back opens the
  app;
- the login screen showed without the dialog while the location was off (before 2026-12-17,
  when the login screen went).

On a phone with Google Play services, Google's own warning "No location access" may lie over the
dialog for a moment after the location is switched off.

**Not yet verified: a login that succeeds, and an upload that is accepted – including a real
deletion, creation and move.** As of 2026-12-17 nothing has been written to an OSM server by the
app, neither the sandbox nor the live one, in any run recorded here. The requests and the
decisions around conflicts, removals, new objects and moves are covered by `OsmApiTest` and
`UploaderTest` against a fake server.

Run against the real sandbox without an account (2026-12-17, `osm.server=dev`, a made-up client
id, read-only emulator):

- the places of the sandbox are downloaded and shown;
- an upload with an invalid token: the server refuses it, the app says "OpenStreetMap did not
  accept the login. Please log in again.", the stored login is gone, the edit is still there, and
  the upload dialog offers "Log in" again;
- "Log in" opens the sandbox's own site in a browser tab.

What is left, in this order. It needs an account on the sandbox and an OAuth application
registered there (see [OpenStreetMap login](#openstreetmap-login), also for why the sandbox build
belongs on an emulator and not on the phone used for the live map):

1. Sandbox: log in from the upload dialog; the dialog shows the name by itself.
2. Sandbox, one upload each, the result compared with `GET /api/0.6/node/<id>` (a deleted node
   answers 410): a confirmed POI, changed tags, a new POI, that POI moved, that POI deleted.
3. Sandbox: the removal and the move of a node that a way uses (the first must end as `was:…`
   tags, the second must be refused), and a POI changed on the website after the app downloaded
   it (409, then merged, or the user's choice).
4. Live, on a phone: log in, then the same kinds of edit, each a true one found on the street. Test
   edits do not belong on the live map. Look at each changeset on openstreetmap.org afterwards.

**Not yet verified: the placing mode under a real finger.** On the emulator the map was dragged
with single-finger swipes and zoomed with the mouse wheel; a pinch, and placing a pin while
walking with a moving GPS position, have not been tried.

**Not yet verified: scanning with a real phone.** The emulator's camera shows a sharp, evenly
lit picture. Small codes, reflections on a window, focus, low light and the torch button (the
emulator's camera has no light) have not been tried.

To repeat the scan on the emulator: `adb emu virtualscene-image wall /path/to/code.png` puts a
picture on the poster in the emulator's virtual room (the same command without a path restores
the default). With the camera showing, hold Alt (Option on a Mac) and use the mouse and the
keys W A S D to turn round and move up to the poster, which is behind the starting position.
The emulator shows a new picture a few seconds late, so the first scan after a change may still
read the previous code.

**A name in capitals, on the emulator** (2026-12-22, a read-only copy at the BHV position): with
the method "OCR + AI parsing" and a poster reading `PHARMACIE DE L'EGLISE`, the review opened
from the quick menu showed the name "Pharmacie de l’Église", and under "Show OCR text" the
capitals as they were read; a poster reading `IKEA` gave "IKEA", from the brand index. Gemini
Nano does not exist on the emulator, so the text was parsed by the fallback without a model. Not
tried: Gemini Nano and Claude as readers – their answer goes through the same step – the AI icon
of the editor, and saving the result. Without a window the camera cannot be turned by hand: the
emulator was started with `-grpc <port>` and the camera put in front of the poster with two
`setPhysicalModel` calls on that port, position (−2.3, 0.32, 2.7) and rotation (0, −150, 0).

**The keyboard in the review, on the emulator** (2026-12-26, a read-only copy, the same method
and a poster with a name, a website, a phone number and opening hours; the keyboard's state read
from `dumpsys input_method`): a tap on the "Name" field brought the keyboard up; a tap on the
checkbox of "Website" unticked it, took the keyboard away and left no field focused; a tap on the
"Website" field brought the keyboard back; ticking the box again took it away; a tap on the same
field brought it back, and a typed letter went into that field. "Cancel" stored nothing. Not
tried: the review opened from the AI icon of the editor (the same dialog), and a phone.

The [app icon](#app-icon) was looked at on the same emulator's home screen, under its round
mask. The one-colour version for themed icons was only checked as a drawing of the same paths
in a browser, not on a launcher with themed icons switched on.

**The street map of OpenFreeMap** (2026-12-22, on a read-only copy of the emulator, at the BHV):

- the map with street names and its own POI icons under the markers; sharp at the maximum zoom;
  the switch to aerial imagery and back, the attribution changing with it;
- a tap on a marker, a tap beside it, a long press, and the placing mode with "Next" enabled;
- without a connection: the whole map when the library still had it from an earlier start; the
  markers and the position on the plain background when its cache had been deleted, and the map
  filling in by itself once the connection was back;
- walking (a new position every second for 40 s, starting from a deleted cache at the default
  zoom): one request per tile and none dropped. Before the camera was kept off whole zoom
  levels, the same walk requested a tile of zoom 12 two or three times and dropped it at least
  once in two runs out of three.

Not tried: a slow connection (the emulator's speed setting had no effect on the downloads), and
a real phone.

**House numbers and names on the map** (2026-12-26, on a read-only copy of the emulator, at the
BHV):

- the street map with house numbers and street names, the bus stop "Hôtel de Ville" with its
  icon, and no shop or restaurant of the style's own; no house numbers one zoom level further
  out;
- the names beside the markers, below, above, left and right of them, none on a marker or on
  another name; the closed "Le Drapeau" in grey; a name of two lines; no house number or street
  name under a name or a marker; a name partly under the blue dot of the position;
- a tap on the name "Crêperie Elo" opened the quick menu of its POI;
- aerial imagery: the names stay and can be read, the house numbers go with the street map;
- without a connection and with the library's cache deleted: the markers and the position on
  the plain background, no names; map, house numbers and names by themselves once the
  connection was back;
- on the first start after the emulator had booted, when requests still timed out: the street
  map came without house numbers at first, and one name without its apostrophe (above). A
  restart of the app showed both.

Not tried: walking (whether names change sides while the map follows the device), names in
other scripts than Latin, and a real phone.

**House numbers from the download** (2026-12-28, on a headless emulator, phone size):

- at the café the user named (Avenue de la Bourdonnais, Paris 7e). Before: one number, "1t",
  on the whole screen at the default zoom. After: 1358 numbers stored for the download (1353
  nodes, 5 buildings). At the default zoom they stand all over the screen, 51, 59 and 61 on
  the café's side of the street and 42, 44 and 48 across it; 53 and 55, between the markers
  next to the café, are left out there. One level closer 47, 49, 53, 55, 59, 61 and 63 stand
  along the row of markers, 53 and 55 beside the café's marker. At zoom 19 each number stands
  at its door, none moved aside;
- the same without stepping aside, tried first: at the default zoom no number beside the row
  of markers, and at zoom 18 neither 53 nor 55;
- aerial imagery: the numbers stay and can be read;
- started at zoom 16.6: numbers; at zoom 16.4: none; two wheel steps out and two back in:
  numbers again;
- at the BHV: numbers between the markers at the default zoom (9, 11, 48, 55, 56 …), more of
  them one level closer. After a wheel step in, one out, another out and one in, the map was
  at the default zoom to the eye and had no numbers: the layer then began at zoom 17. Hence
  16.5;
- Berlin Mitte (Gipsstraße), where buildings, doors and other objects carry whole addresses:
  before "every address once", 18, 18A and 30 stood twice on one screen; after it once each,
  and 1155 numbers were stored instead of 1267;
- "Remove downloaded data": markers and numbers gone, the three tables empty, the street
  map's own street names where the POI names had been;
- an install of 2026-12-17 updated to this build: the stored areas counted as old, the one at
  the device was fetched again by itself on the first start and had its numbers.

Not tried: a tablet, a real phone, walking, a place where the addresses are only interpolated
or only on POIs (there the map has no numbers), and how long storing the numbers of a download
takes on a phone.

**Back to the device when the app returns** (2026-12-26, on a read-only copy of the emulator,
at the BHV; where the map looked was read from the stored list centre after each step):

- the map dragged 60 m away, the home screen, the app again: the map on the device, the "my
  location" button showing that it follows;
- the same with the phone put to sleep and woken instead of the home screen;
- the device somewhere else on return (300 m off, set while the home screen was up): the map
  there;
- the phone turned sideways and back with the map dragged away: the map stayed where it was;
- "+" and the map dragged under the pin, the home screen, the app again: the pin on the same
  spot, "Cancel" and "Next" still there;
- a POI selected and its editor open, the home screen, the app again: the editor still open,
  the map on the device underneath, the POI still selected after back.

Not tried: a real phone with a lock screen that asks for a PIN, split screen, and coming back
through the login page of the browser.

**The icons on the markers** (2026-12-26, on a read-only copy of the emulator, at the BHV, with
the 466 unit tests passing):

- every marker with CoMaps' icon in a white ring: fork and knife, burger and cup on orange,
  T-shirts, bags and glasses on purple, a bed on dark brown, a cross on brown; a cash machine
  as a grey card and drinking water as a blue drop, both on white; one place without an icon
  as an empty grey disc;
- a cinema that had been checked in a green ring; a café and a library nobody had edited for
  years in a yellow one; two closed fast-food places grey all over, their names grey;
- "Still here" on a fast-food place: its ring green once the pin had left it;
- a tap on a marker and on a name: the pin, with a grey disc in its head for the closed place;
- the names beside, above and below the larger markers as before;
- two levels out: smaller markers with the drawings still readable; three levels out, at zoom
  14, markers as small as the dots were, told apart by colour and ring;
- over aerial imagery: icons and rings read well;
- the picture of all 305 icons (`--sheet`), each beside CoMaps' original: no drawing differed.

Not tried: a real phone and another screen density than the emulator's (420 dpi), a phone held
sideways, how long the icons take to read on a slow phone, and a file that cannot be read.

**The sheet, the pin and the markers without numbers** (2026-12-26, on a read-only copy of the
emulator, at the BHV, with the 440 unit tests passing):

- the map with a dot for every POI in view, white, green, grey and with the yellow ring, no
  numbers, the names to the left of most and to the right, below or above where the left was
  taken; house numbers and street names as before;
- a tap on a dot and a tap on a name: the red pin in place of the dot, the name in red beside
  it, the preview with its handle; attribution, "+" and the status line riding above it; no
  other name changed sides;
- dragging the handle up slowly: the editor appeared under the finger and ended at the top;
  dragging it down: the preview; pushing the preview down: nothing selected;
- a tap on the handle from the preview and from the editor; the arrow in the editor; back from
  the editor and from the preview; a tap beside all markers;
- with a letter typed into the name: dragging down by the handle sprang back and asked
  "Discard changes?", "Keep editing" kept it; pulling the form down did not move the sheet and
  asked nothing; back asked; "Discard" left the preview. Without changes, pulling the form down
  at its top led to the preview;
- "Still here" in the preview: "Checked", the pencil, the upload badge, the disc in the pin
  green;
- adding: "+" with a POI selected hid the sheet; the type chooser; the editor at the upper
  stop; dragging it down asked "Discard this new POI?";
- moving: "Move…" hid the sheet and showed the pin of the placing mode on the POI with no red
  pin under it; back returned to the editor at the upper stop, and back again to the preview;
- dumping the screen for a screen reader with the preview open opened no editor and ended no
  selection;
- the selection staying while the map was dragged, with "my location", over aerial imagery –
  where dots, pin and names read well – and when the phone was turned;
- a POI tapped below where the preview comes up, at the right edge: the map moved it to 56 dp
  above the sheet and clear of "+";
- zoomed out: smaller dots; from zoom 15 down no names; two levels out "Zoom in to see all the
  POIs.", four levels out the 400 nearest as a patch of small dots in the middle;
- a phone held sideways: the sheet 640 dp wide in the middle, the buttons of the preview
  beside its text, the editor at the upper stop with the map on both sides. There, "+" beside
  an editor without changes closed it and started the placing mode; with changes, "+" and the
  upload button asked "Discard changes?" and did nothing else;
- turning the phone with the editor open: still open, at the upper stop;
- the keyboard: the bottom button of the editor above it, the sheet unmoved.

Between two steps the emulator stood still for minutes at a time, because the Mac went to
sleep; steps taken then looked like taps that were ignored. They were repeated with the Mac
kept awake.

"+" and "my location" changed places later the same day; the list above names them where
they were then. Checked afterwards, again on a read-only copy of the emulator at the BHV: "+"
as the last button of the column at the top right, "my location" alone at the bottom right and
moving up with the preview of a selected POI; after a drag of the map its icon showed that
tracking was off, and a tap brought the map back to the device; "+" started the placing mode,
where only the layer switch was left at the top right and "my location" stood above the panel;
"Cancel" brought all buttons back. While a download ran, "+" did nothing, as before. Not
checked there: the phone held sideways.

"My location" ending the selection (2026-12-28; in the list above the selection still stayed
with it), on a read-only copy of the emulator at the BHV:

- with a POI selected and the map following the device: the tap took the red pin and the sheet
  away, and the button went back down to the lower edge; the map did not move;
- after a drag of the map and a tap on another POI: the tap did the same and brought the map
  back to the device (the list centre read from `shared_prefs/app.xml`);
- leaving the app with a POI selected and coming back: still selected, its preview up;
- "Move…" in the editor, then "my location": the map went to the device ("33 m from where it
  is on the map now."), the panel stayed, and "Cancel" returned to the editor of that POI;
- the phone held sideways, the editor open beside the button: without changes the tap closed
  the editor and ended the selection; with a letter typed into the name it asked "Discard
  changes?", the map went to the device behind the question, and "Keep editing" left the
  editor as it was.

Not tried: "Discard" in that question, a tablet, a real phone.

Not tried: a screen reader (TalkBack) itself, the dark theme and a large font with the sheet,
the question about a conflict asked from the preview, the AI button, an upload running while
the sheet is moved, a tablet, walking with the map following the device, and a real phone –
above all how the drag feels under a finger, which an emulator driven by commands cannot tell.

The update check (2026-12-25), on a read-only copy of the emulator and against the real release
`v0.3` on GitHub, with a debug build made with `-Pupdate.github=tbo47/stillthere` whose
`versionName` had been set back to 0.2:

- the dialog with the version, the size and both buttons; "Later"; the line in the menu;
- "Download" in the menu, which opened Chrome on the address of the APK;
- no dialog after a restart on the same day, and the dialog again with the clock a day ahead;
- a first start right after the emulator had booted got no answer: nothing was stored, and
  the next start asked again;
- a build of version 0.3 installed over it: no dialog and no line in the menu, although the
  stored answer was still there;
- an ordinary debug build did not ask GitHub, not a day later either.

Not tried: downloading and installing the APK from the browser, which is Chrome's and
Android's part, and a real phone.

Nothing asked at the first start, the invitation and the Claude key (2026-12-26), on a
read-only copy of the emulator. Days of use were set by writing `use_days` and `last_use_day`
into the preferences file `survey` of the debug build, and the file was read after each step:

- a first start with no data and no permission: Android's location question, then the map; no
  other dialog and no button in the corner; `wifi` and `cells` false, `decided_day` 0;
- on the third day of use the invitation, all of it on one screen. "Not now" stored
  `decided_day` 3 and nothing came after a restart; a tap beside the dialog did the same;
  "Turn on" set both switches, the button appeared, and no second dialog followed;
- after that yes on day 3: no suggestion about the scan limit on day 5, the suggestion on
  day 6;
- the three cases of an install that had been asked at its first start, each with the file an
  old version would have left: never answered – both switches off, no dialog; yes – recording
  went on; no – `decided_day` set, no invitation. `intro_seen` was gone in all three;
- the app brought back on a new day with the menu open: no invitation over the menu, the
  invitation as soon as "Close" was tapped;
- the menu line with both switches off and with Wi-Fi alone; a switch turned on in the
  settings, and off again: no dialog after either;
- the AI settings with Claude selected: note, both buttons and the field on one screen. An
  invented key was refused by the real API, the line under the field said so, and nothing was
  stored. "Get a key" opened the Console's sign-in in a browser tab, and Back led to the
  dialog as it was left. Without a connection the same key was stored. "Paste" took a copied
  POI name into the field, which was then refused without a request.

Not tried: a key that Anthropic accepts (none was at hand), the page behind the Console's
sign-in, the invitation with the phone held sideways, a screen reader, and a real phone.

## Not done

Deliberate limits of this first version:

- A new POI is always a node. Areas cannot be drawn, and a new POI gets no address tags.
- Only a node that nothing refers to can be moved. The outline of a building, or a POI that is
  a corner of one, stays where it is.
- Nothing warns of a duplicate when a POI is added next to an existing one of the same kind;
  the user sees the markers and their names and decides. And if the answer to a creation is lost on
  the way, the next upload creates the POI again (see [Upload](#upload)).
- The list of types for new POIs is a snapshot of taginfo's counts and is not refreshed
  automatically; its synonyms and the common choices are hand-picked, and it is English only.
- Only a node that nothing refers to is really deleted. An area or a member node is retagged
  `was:…` and keeps its other tags (name, address); cleaning those up, or deleting the shape, is
  left to a desktop editor.
- One changeset per upload, whatever the distance between the edited POIs.
- Only age gets a yellow border; `fixme` tags and values such as `shop=yes` are not pointed
  out.
- No presets: type labels are derived from tag values (96 have a wording of their own) and
  are English only; the editor has
  dedicated controls for name, cuisine, opening hours and scanned links only, everything else
  is edited as raw tags.
- The cuisine lists are a snapshot of taginfo's counts; they are not refreshed automatically,
  and the suggestions per kind of place and per country are hand-picked.
- A brand is suggested in the editor only, one POI at a time. Nothing marks such POIs in the
  list, and there is no "fix all": tag changes that nobody looked at one by one are mechanical
  edits, which OpenStreetMap wants discussed first. Typing mistakes in names are not guessed,
  and the kind of place is not corrected from the brand. A `brand:wikidata` that is already
  there is questioned only when the POI's name is exactly that of another brand of its kind
  (see [A brand the tags do not name](#a-brand-the-tags-do-not-name)).
- The question about the previous business's tags ([A completely different
  name](#a-completely-different-name)) depends on the name and the kind of place alone. A name on
  a POI that had none does not trigger it by itself, nor does another subtype under the same main
  tag (a nursing home that became another social facility). Removing cannot be undone in the
  editor, except by leaving it with "Discard".
- The kind of place is changed in the editor only; the preview has no shortcut for "something
  else is here now".
- An object with `historic=*` or another main key that is no POI by itself is listed only while
  its POI key comes first in the [main-key list](#what-counts-as-a-poi). Made an office,
  healthcare or leisure place, it disappears from the map of the app after the upload. The tags
  are right; the rule for what is listed is older than the change of type.
- The brand data is as new as the APK, not newer: the app does not fetch name-suggestion-index
  itself. And the build takes the tip of NSI's main branch, not a release, so two builds of the
  same source on different days differ, and the build needs Python 3
  (see [Where the data comes from](#where-the-data-comes-from)).
- Opening hours with seasons, ranges or lists of dates, week numbers, sunrise/sunset, comments
  or fallback rules can be kept and deleted, but not edited in the form. Only a rule for a
  single day of the year is.
- The [days of the year](#days-of-the-year) are a fixed list: four everywhere, two more in
  France and two in the United States, each offered only in the weeks around it. No other
  country has days of its own, there is no way to pick any other date, and nothing is offered
  for holidays that move with Easter. The label of Thanksgiving is English, like the rest of
  the app's own text.
- The AI scanner is not told about notices with dates ("24 Dec: 9h-16h"): its prompt knows
  weekdays only, and what it makes of such a notice has not been tried.
- From a QR code only a web address is taken. Phone numbers, e-mail addresses and contact
  cards in a code are shown as text and not stored. Only QR codes are read, no other barcodes.
- A link is scanned or pasted; there is no field for typing one, that is done under "All
  tags". Phone and e-mail have no control.
- From the clipboard only a web address is taken, and only the first one. An account name
  without an address (`@le_troquet`) is not understood, and nothing but the "Paste link" button
  reads the clipboard: a link copied before the editor was opened is not offered by itself.
- Of the social networks only those in the table of [Kinds of link](#kinds-of-link) are
  recognised; a TripAdvisor or Pinterest page (`contact:tripadvisor`, `contact:pinterest`) is
  offered as a website.
- Two addresses count as the same site when their hosts are equal apart from `www.`. The app
  does not know that `menu.bistro.example` and `bistro.example` belong together, so a redirect
  between them is taken for a forwarder; "Use the link in the code instead" is the way out.
- A site that can only be reached over unencrypted `http` is not followed on a phone; its link
  is offered as printed.
- Data is fetched for where the user is or looks, not ahead of them. After a failed download the app does not try again by itself
  when the connection returns. No background upload: edits that wait are pointed out, but only
  on the screen of the app, not with a notification.
- When the user and somebody else have both moved the same node, the user's position wins without
  a question.
- No use without the GPS, not even to look at the map or to upload what waits. A phone on
  which the location cannot be switched on (forbidden by an employer, for instance) cannot use
  the app. A device without a satellite receiver can: the gate asks for the location switch, not
  for the receiver.
- The GPS and the survey stop when the app leaves the screen. With the screen off or another app in
  front nothing is recorded, and the first exact position after a long time away takes some
  seconds.
- Unless "Over Wi-Fi only" is switched on, the survey sends over any connection, mobile data
  included (by a rough estimate a few hundred kB for an hour's walk; not measured). "Wi-Fi"
  there means Wi-Fi or a cable, also a metered hotspot. There is no button just for sending the
  scans now ("Upload" in the upload dialog sends them along) or to empty the queue, and no way to look at what was recorded. Nothing is sent while the app's
  process is not running: scans kept back for Wi-Fi go when the app is next opened.
- The reminder about Android's scan limit has no "never again": it returns every thirty days
  of use for as long as the limit is on and Wi-Fi networks are recorded.
- No Bluetooth beacons, although BeaconDB takes them. No CDMA and TD-SCDMA cells.
- The OpenCelliD token is stored as it is typed, in the app's preferences, like the other
  settings; it is in the app's backup. It is checked only by using it.
- The invitation to record has no "never ask again"; it returns every thirty days of use for
  as long as nothing is recorded.
- Claude reads signs only with a key of the user's own, from an account with Anthropic that
  is separate from the Claude app and its subscriptions. There is no signing in with Claude
  instead: that needs a server and a domain of the developer's, see
  [AI settings dialog](#ai-settings-dialog). The key is stored as it is typed, in the
  preferences file `ai`, and is in the app's backup; it is checked for being accepted, not
  for credit.
- No offset correction for aerial imagery. No zoom-to-fit of the listed POIs.
- A name the AI scanner reads in capitals gets its accents back only in France and only for a
  list of words, and an acronym with a vowel that is no known brand becomes a word ("Ratp"): see
  [A name read in capitals](#a-name-read-in-capitals).
- Opening hours read from a photo are put into `opening_hours` syntax only part by part, where
  every word of a part is known ([From a photo](#from-a-photo)); any other part stays as the
  model wrote it, and the review then says that it could not be fully parsed. The app has no
  full validator of the syntax. Without a model (`OcrFallbackParser`), a line of the sign counts
  as opening hours only when it holds an abbreviated English or French day (`Mo`, `Mon`, `Lun`)
  or the word "Open" or "Hours", and after it a time with minutes: "Lundi 9h-19h" is not picked
  up.
- The whole UI is in English.

Loose ends:

- The User-Agent has no contact address or URL yet. The OSM tile usage policy asked for one
  before wider distribution; since 2026-12-22 the app no longer uses those tiles.
- Overlapping markers are not spread apart.

## Porting to iOS

| Android | iOS counterpart | Notes |
|---|---|---|
| `core/` (pure Kotlin) | Swift, file by file | Uses only strings, maps, sets, regular expressions, dates, Unicode normalisation, JSON |
| JUnit tests | XCTest | Translate together with `core/`; `NsiTest` needs the two brand files in the test bundle |
| MapLibre Native Android | MapLibre Native iOS | The same style file (`map/bright.json`) from the bundle; add imagery and the app's layers when it has loaded – house numbers, markers, pin and names are `MLNSymbolStyleLayer`s with the properties and in the order listed under [Map](#map), which are the style specification's and exist on both platforms; keep the camera off whole zoom levels ([Map](#map)); set the User-Agent through the network configuration |
| Marker bitmaps drawn on a `Canvas` from `map/poi_icons.json` (`markerBitmap`) | The same file from the bundle; a `UIGraphicsImageRenderer` and one `CGPath` for each shape (`move`, `addLine`, `addQuadCurve`, `addCurve`, `closeSubpath`), given to the style with `setImage(_:forName:)` | No SVG code is needed: see [POI icons](#poi-icons). `PoiIcons` is plain Kotlin and translates with `core/`. Read the file off the main thread |
| OkHttp | URLSession | Set the User-Agent on every request |
| SAX parser | `XMLParser` | Also event-based, so the parser translates directly |
| SQLiteOpenHelper | SQLite (directly or through GRDB) | Same schema; a new app can start at version 3 |
| A pin drawn over the map view | The same: an image in a `ZStack` over the map, its tip at the centre | Not a map annotation: the pin must not move with the map. Read the position from the map's camera (`MLNMapView.centerCoordinate`) |
| The sheet of the selected POI (`BottomSheetScaffold`, a standard bottom sheet with three stops) | A sheet with detents that leaves the map usable: `.sheet` with `.presentationDetents([.height(preview), .large])`, `.presentationBackgroundInteraction(.enabled(upThrough: .height(preview)))` and `.presentationDragIndicator(.visible)`; or a view of the app's own in the `ZStack` if that proves too rigid | Translate `core/sheet/PoiSheet.kt` and its tests first: they say where the sheet belongs and what a move by hand means. The preview detent is as high as the measured preview. Unsaved changes must survive a swipe down: `.interactiveDismissDisabled` while the editor has changes, and the question instead. Check that the selection binding is not cleared by the system's own dismissal before the app has decided |
| Attribution, "my location", status line and messages riding on the sheet | A `VStack` aligned to the bottom of the `ZStack`, offset by the sheet's visible height up to the preview's | With `.sheet` the height has to be read from the detent; they must not be covered by the preview |
| The map back on the device when the app returns: `onStop` without `isChangingConfigurations`, then `onStart` | `scenePhase` going to `.background` and back to `.active` (or `UIApplication.didEnterBackgroundNotification` and `willEnterForegroundNotification`) | Locking the phone sends an iOS app to the background too. A turn of the phone does not, so there is nothing to tell apart. `.inactive` alone (the app switcher, a system alert) is not "away" |
| The red pin of the selected POI | A symbol layer with one feature, as on Android | Not an annotation view: it has to take part in the placing of the names |
| Long-press listener of the map | A `UILongPressGestureRecognizer` on the map view, converted with `convert(_:toCoordinateFrom:)` | |
| `FlowRow` of filter chips | A wrapping layout (`Layout` protocol) of toggle buttons | For the cuisine chips |
| Snackbar with action | A transient banner with an "Undo" button | SwiftUI has no snackbar of its own |
| SharedPreferences `auth` | Keychain | The token is a secret |
| SharedPreferences `app` | UserDefaults | |
| Custom Tab + intent filter | `ASWebAuthenticationSession` with callback scheme `stillthere` | It handles the redirect itself; register the scheme in Info.plist |
| LocationManager | Core Location (`CLLocationManager`, when-in-use permission) | `desiredAccuracy = kCLLocationAccuracyBest`, `distanceFilter = kCLDistanceFilterNone`, for the same reason as the high-accuracy request here |
| The GPS gate: `isLocationEnabled`, `MODE_CHANGED_ACTION`, the two settings pages | `CLLocationManager.locationServicesEnabled()` (not on the main thread), `authorizationStatus` and `accuracyAuthorization == .fullAccuracy`, all looked at again in `locationManagerDidChangeAuthorization` | Only the app's own settings page can be opened (`UIApplication.openSettingsURLString`); there is no public address for the system's Location Services page, so the dialog has to describe the way there. iOS asks once only: after a refusal always show the way through the settings. Apple's review may object to an app that does nothing without the location: check the guidelines first |
| Recording cell towers and Wi-Fi networks (`SurveyCollector`, `core/survey/`, `data/survey/`) | **Nothing.** iOS has no public way to list the Wi-Fi networks in range or to read a cell's identity (`NEHotspotNetwork.fetchCurrent` gives the connected network only, and Core Telephony no cell identity) | Leave out the whole [survey](#survey): the invitation, the button on the map, the settings, the suggestion and the queue. `UIBackgroundModes: location` is not needed either |
| Custom Tab on `<web base>/user/new` ("Create an account") | `SFSafariViewController`, or the same `ASWebAuthenticationSession` as the login | OpenStreetMap's login form has a "Sign Up" tab, so the login session alone already lets a newcomer register |
| CameraX + ZXing | AVFoundation: `AVCaptureSession` with an `AVCaptureMetadataOutput` limited to `.qr`, or VisionKit's `DataScannerViewController` | The system reads the code, so `QrDecoder` has no counterpart. `NSCameraUsageDescription` in Info.plist. Torch: `AVCaptureDevice.torchMode`. The simulator has no camera: scanning can only be tried on a device, everything after it through `LinksTest` |
| The clipboard, read at the tap on "Paste link" (`LocalClipboard`, Android's `ClipboardManager`) | SwiftUI's `PasteButton` or UIKit's `UIPasteControl`; otherwise `UIPasteboard.general.string` | Reading `UIPasteboard` from code makes iOS (16 and later) ask "Allow Paste" when the text comes from another app, until the user allows it for good in the app's settings. The system's own paste button is tapped by the user and asks nothing, at the price of its fixed look. `UIPasteboard.general.hasURLs` and `hasStrings` say what is there without reading it. Everything after the read is `Links.pasted` and `LinksTest` |
| `LinkResolver` on OkHttp | URLSession with a delegate whose `willPerformHTTPRedirection` passes `nil` | That stops the automatic following, so each hop can be recorded. `httpMethod = "HEAD"`, no cookie storage, 2.5 s timeout |
| Compose | SwiftUI | Time picker: `DatePicker` in hour-and-minute mode |
| Adaptive launcher icon: background, foreground and one-colour layer | An app icon set with one opaque 1024 × 1024 picture, square corners (the system rounds them) | Render the SVG of [App icon](#app-icon), using the square from 18 to 90 of its canvas as the whole picture; the shop then takes 72 % of the width. The one-colour layer is the start for the tinted variant |
| `app_name`, the label under the icon | `CFBundleDisplayName` = "Still There" in Info.plist | The home screen cuts a name after about 12 characters there too, so no subtitle in it; the App Store name is set apart from it and may be longer |
| `BuildConfig` fields from `local.properties` | An untracked `.xcconfig` | For the client id and the server choice |
| Assets `nsi.jsonl`, `regions.jsonl`, made by the Gradle tasks `fetchNsi`, `fetchBorders`, `generateNsi` | Bundle resources made by a "Run Script" build phase | The files and `tools/build_nsi.py` are used unchanged (a Mac with Xcode has Python 3). The phase replaces the two fetch tasks: `curl -fL --etag-compare f.etag --etag-save f.etag -o f <url>` downloads only what changed; then run the script with `--out` pointing into the built app's resources. Keep the rules of [Where the data comes from](#where-the-data-comes-from): go on with the earlier file when offline, check a download before it replaces the old one |

Things that cost time on Android and will have equivalents:

- Tile servers block the map library's default User-Agent (see [Map](#map)).
- Reading 6 MB of JSON Lines takes a moment: do it off the main thread, and line by line rather
  than as one document.
- Time formatting for tags must not follow the device locale: `opening_hours` and `check_date`
  always use Western digits (`Locale.ROOT` here; `en_US_POSIX` on iOS).
- The same for a day of the year in a tag: English month codes and two digits (`Jan 01`). The
  chip and the line under a dialog's title do follow the device: here the pattern Android gives
  for the skeleton `MMMMd`, on iOS `setLocalizedDateFormatFromTemplate("MMMMd")`. Format a date
  in a leap year, so that 29 February has one.
- A way or relation must be sent back with exactly the node ids and members it was downloaded
  with; the app never looks at them otherwise.
- Whether a node may be deleted can only be learnt from a `/map` answer, which lists the ways
  and relations using it. Keep that flag when the object is later fetched on its own.
- A phone refuses unencrypted requests (App Transport Security on iOS, the cleartext rule on
  Android), and unit tests on a desktop do not. This hid that `http://` QR codes were never
  followed until it was tried on the emulator. Keep the "`https` first" step and its tests
  (see [Where the link leads](#where-the-link-leads)) rather than switching the protection off.
- Translate `Links` together with `LinksTest`: the test names the cases (share pages, posts,
  look-alike domains) that are easy to get wrong.
- Translate `Uploader` together with `UploaderTest`: the order of requests the tests expect is
  the specification of conflict handling, removals, new objects and moves.
- The yellow border needs the object's `timestamp` from the download, stored with the object;
  it is the only thing that field is used for. Compare days, not instants, and keep the limit
  inclusive (exactly 1825 days counts).
- Translate `NsiIndex.match` and `NsiApply.changes` together with `BrandMatchTest`. Its index
  is a dozen invented brands in the test itself, so it runs without the brand files, and each
  test is one rule of [A brand the tags do not name](#a-brand-the-tags-do-not-name).
- Translate `PoiTypes` together with `PoiTypesTest`, and keep the test that runs every type
  through the POI rules: a type the rules reject would disappear the moment it was added.
- Do not take the position under the pin from "the map stopped moving" alone; see the two
  findings under [Map](#map). Whatever the iOS library does, try a zoom that is not a touch
  gesture and compare the position and zoom the app believes in with what the map shows.
- Unit tests cannot reach the database layer here (it needs the platform's SQLite). What it
  does with new and moved POIs was checked by reading the database file after each step on the
  emulator; on iOS, where SQLite runs in unit tests, those steps are worth writing as tests.
- Translate `UploadReminder` together with `UploadReminderTest`, and evaluate it on a timer and
  when the app comes to the front, not only when the data changes.
- Translate `AutoDownload` together with `AutoDownloadTest`; it is one function. Around it,
  three things matter: mark the download as running in the same state change that records
  "no data here" (otherwise the red line flashes); keep the hold after a failure (a phone
  without a connection reports a new position every second); and evaluate the rule when the
  editor closes, not only when the position changes.
- Translate `EditMerge` together with `EditMergeTest`. Around it, hand the version the user saw
  to the function that saves, not just the key of the object: by then a download or the
  comparison in the background may have stored another one. And keep the reading, changing and
  writing of an edit in one step (the app uses a mutex), but never hold it during a request.
- Do not put a login in front of the app: Google Play's review cannot create accounts, and Apple's
  App Review asks for the same. Offer it at upload, as [Logging in](#logging-in) describes. The
  only question of the first start is the location; keep to the table under
  [What the app asks, and when](#what-the-app-asks-and-when) for the rest.
- The Claude key is entered as on Android ([AI settings dialog](#ai-settings-dialog)):
  `SFSafariViewController` for "Get a key", `UIPasteboard.general.string` for "Paste" (iOS
  shows its own paste notice), the same check with URLSession, and the Keychain for the key.
  iOS has one more way that Android has not: Anthropic's App Attest, in beta, lets an app
  from the App Store call Claude with no key in it at all – but it bills the developer for
  every user's photos, where a key of the user's own bills the user. That is a decision
  about money, not about code.
- A position request that does not say "best accuracy" lets the system save power by leaving
  the satellites alone. On Android the request needed an explicit quality before the fused
  provider used GPS (see [Location](#location)); check on a device, outdoors, that the reported
  accuracy really goes down to a few metres.
- Should the survey ever be ported to another platform that can scan: take the position from
  the satellites only, pair a scan with the position at the moment its result arrives, and
  never upload from a simulator. `SurveyRulesTest`, `SurveyFormatsTest` and
  `SurveyUploaderTest` are the specification.
- The [update check](#update-check) has no counterpart: an app from TestFlight or the App Store
  is updated by them, and there is no installing a build from a web page. Leave `core/update/`
  out.

## Credits and licences

Still There is licensed under Apache-2.0, see [LICENSE](LICENSE).

| What | Licence | How it is used |
|---|---|---|
| OpenStreetMap data | ODbL | Downloaded at run time, and what the street map is drawn from; credited on the map and in the menu |
| OpenFreeMap | A free public service, see its [terms](https://openfreemap.org/tos/); its code is MIT | Map tiles, fonts and icons of the street map at run time; credited on the map and in the menu |
| OpenMapTiles | BSD-3-Clause, design CC BY 4.0 | The schema of those tiles; credited on the map, as its licence asks |
| "Bright" map style (OpenFreeMap's fork of OSM Bright GL Style) | BSD-3-Clause, design CC BY 4.0 | A copy with one change ([Map](#map)) is bundled as `map/bright.json`; named in the menu, which says that it was changed |
| Noto Sans, Maki icons | SIL Open Font License 1.1, CC0 | The lettering and the icons of the street map, fetched from OpenFreeMap at run time |
| Esri World Imagery | Esri terms of use | Tiles at run time; credited on the map |
| CoMaps (with what it inherited from Organic Maps and MAPS.ME) | Apache-2.0; © 2020 My.com B.V. (Mail.Ru Group), 2025 Organic Maps Contributors, 2026 CoMaps Contributors | Its map icons, converted into outlines, and its choice of an icon for a tag are bundled as `map/poi_icons.json` ([POI icons](#poi-icons)). The file names the source, the licence, the copyright holders and that the icons were changed; so does the menu. No code of it is used |
| name-suggestion-index | BSD-3-Clause | Data converted into `nsi.jsonl` and `regions.jsonl` |
| country-coder | ISC | Border data converted into `regions.jsonl` |
| MapLibre Native | BSD-2-Clause | Library |
| ZXing | Apache-2.0 | Library; named in the menu dialog |
| AndroidX (CameraX and the others) | Apache-2.0 | Libraries |
| taginfo | ODbL (it is OpenStreetMap data) | The order of the cuisine lists follows its use counts of 2026-12-14, the choice of link keys and the list of types for new POIs those of 2026-12-15; nothing is fetched at run time |
| Network Survey (`com.craxiom.networksurvey`) | Apache-2.0 | Its scheme for a community survey was reimplemented: what is worth keeping, the opt-out rule, batches per database, the OpenCelliD file and how the answers of both servers are read. No code was copied, and its shared OpenCelliD key is not used |
| BeaconDB | Its own terms, see beacondb.net | Scans are sent to it at run time, if the user said so |
| OpenCelliD | CC BY-SA 4.0 | Cell scans are sent to it at run time, with the user's own access token |

## Change log

- **2026-12-14** – First version: everything described above. Late changes the same day: tapping
  a marker picks the nearest one instead of the topmost; tiles show a pencil for unsent edits
  and "closed" on the hours line; per-tag check dates follow their tag; the upload dialog shows
  old and new values; "ATM" label; `OsmApiTest` added.
- **2026-12-14** – Removing a POI: "Delete permanently…" in the editor with confirmation and
  Undo; a free-standing node is deleted, anything else is retagged `was:…`; a removal is never
  applied to a version the user has not seen. New API call `DELETE`, new `data/Uploader.kt`
  (the upload moved out of `Repository`), database schema version 2 (`poi.member`,
  `edit.deleted`), the parser flags members, "removed N POIs" in the changeset comment.
- **2026-12-14** – Cuisine chooser for restaurants, fast food, cafés and food courts: chips with
  suggestions per kind of place and country, a searchable full list, free values. New
  `core/cuisine/Cuisine.kt`, `ui/CuisineEditor.kt`, `RegionIndex.countryAt`. Tests: 71 → 99
  (`CuisineTest`, `UploaderTest`).
- **2026-12-15** – Links from QR codes: a scan icon in the editor's top bar and a section
  "Website and social media" with the POI's links and a "Scan QR code" button. The scanned
  address is tidied, followed through its redirects (`HEAD`, `https` first), recognised as a
  social-network profile or offered as website or – at places that serve food or drink – menu
  (`website:menu`), and added after a confirmation that shows what will be stored. New
  `core/links/`, `data/QrDecoder.kt`, `data/LinkResolver.kt`, `ui/QrScanner.kt`,
  `ui/LinksEditor.kt`; new libraries CameraX and ZXing; new permission `CAMERA`, asked at the
  first scan. Tests: 99 → 131 (`LinksTest`, `QrDecoderTest`, `LinkResolverTest`).
- **2026-12-15** – Adding and moving a POI. A "+" button and a long press on the map start a
  placing mode: a pin fixed in the middle of the map, the map dragged under it, confirming only
  at zoom 17 or closer and – for adding – only where the area is downloaded. A type chooser
  ("What is it?") with 24 common kinds of place, a searchable list of 332 taken from taginfo,
  brands, and tags typed by hand; the editor then opens on the new node. "Move…" in the editor
  for nodes nothing refers to, with "Put back". New objects are created with `PUT …/create`;
  before a move is uploaded the server is asked whether a way uses the node, and if so the node
  stays. New: `core/types/PoiTypes.kt`, `ui/TypeChooser.kt`, `ic_place_pin.xml`,
  `OsmApi.nodeIsInWay`, database schema version 3 (`edit.lat`, `edit.lon`; negative ids for new
  nodes), "added N POIs" and "moved N POIs" in the changeset comment, "New" and "Moved … m" in
  the upload dialog. 96 type labels got a wording of their own ("Bakery" instead of "Bakery
  shop"). Tests: 131 → 160 (`PoiTypesTest`, more in `PoiRulesTest`, `OsmApiTest`,
  `UploaderTest`).
- **2026-12-15** – Brand data from the current name-suggestion-index at every build. The two
  generated files `nsi.jsonl` and `regions.jsonl` left the repository (`app/src/main/assets/`
  is gone). New Gradle tasks `fetchNsi` and `fetchBorders` ask GitHub on every build whether
  NSI's main branch and country-coder's borders have changed (`ETag`), download what has, and
  fall back on the earlier download when offline; `generateNsi` runs `tools/build_nsi.py` when
  an input changed and hands its output folder to the build as assets. The script now reads
  GitHub's zip directly (`--nsi` takes a zip or a folder), writes where `--out` says, records
  the commit in both headers and refuses a result that is far too small. New optional settings
  `nsi.source` and `nsi.python`. `NsiTest` finds the files through the system property
  `nsi.assets`. The build now needs Python 3. Tests: still 160.
- **2026-12-15** – Long untouched POIs are pointed out: a yellow border on the
  tile of a POI whose last edit is five years or more ago and that the user has not confirmed
  yet, and a box at the top of its editor that says "Not edited for N years". New
  `CheckDate.untouchedYears` and `UNTOUCHED_AFTER_DAYS`; the colours moved to `ui/theme/Color.kt`
  (`AttentionYellow`, `NoticeBackground`, `NoticeText`). Tests: 160 → 164 (`PoiRulesTest`).
- **2026-12-15** – A brand the tags do not name: when a POI's name (or `brand`, or `operator`)
  is exactly that of a name-suggestion-index entry of its kind of place and the entry's
  `brand:wikidata` / `operator:wikidata` is missing, the editor shows "Looks like …" under the
  name field with the tags it would add, an optional "Also write the name as …", and the
  buttons "Add tags" and "It is another business" (which writes `not:brand:wikidata`, a tag
  that is also honoured). Existing tags other than the brand's own are never changed, nor is
  the kind of place. New `NsiIndex.match`, `BrandMatch`, `TagAddition`, `NsiItem.idKey`,
  `NsiApply.additions` / `complete` / `rejected`. "Done" on the keyboard now leaves the name
  field. Tests: 164 → 182 (`BrandMatchTest`, one more in `NsiTest`).
- **2026-12-15** – A POI that names another brand than its name stands for is no longer left
  alone: the "Looks like …" box appears with "Replace brand…", which asks once more ("Replace
  the brand?") before the id is overwritten; other `brand:*` tags the new brand does not set are
  removed with it. A POI that names any of the brands its name fits is settled. `TagAddition`
  became `TagChange` (it can also remove), `NsiApply.additions` became `NsiApply.changes`, and
  `BrandMatch` gained `replacedId` and `replacedName`. Tests: 182 → 186 (`BrandMatchTest`).
- **2026-12-15** – A login screen and automatic downloads. While no OpenStreetMap account is
  connected the app shows a login screen instead of the map, with "Log in to OpenStreetMap"
  and "Create an account" (`/user/new`); a build without a client id shows the setup
  instructions there and "Look around without logging in". The location permission is asked
  for after that screen. Where the list centre has no data the app now downloads by itself –
  while following the device once there is a position, while the map is moved by hand at zoom
  15 or closer, not within 200 m of a failed download or of "Remove downloaded data", not
  behind the login screen and not while the editor is open. "No data for this area. Tap to
  download." remains for those cases. New `core/osm/AutoDownload.kt`, `ui/LoginScreen.kt`;
  `MainViewModel` gained `needsLogin`, `lookingAround`, `loggingIn`, `signUpUrl`. Tests:
  186 → 191 (`AutoDownloadTest`).
- **2026-12-15** – Background GPS and survey. The location request is now of the quality "high
  accuracy", every second, without a minimum distance, on screen and – through the new
  foreground service `SurveyService` (type location, notification with "Stop") – off screen,
  until the user stops it with the new button in the top left corner of the map. While the
  service runs the app can record cell towers and Wi-Fi networks along the way and send them
  to BeaconDB (`v2/geosubmit`) and, with the user's own access token, the cells to OpenCelliD
  (`measure/uploadCsv`), following the app Network Survey; scans are driven by satellite fixes
  and by movement, queued in `survey.db` and sent every few minutes. An explanation shown once
  asks whether to record and says what the two databases are; the menu has "GPS and survey…"
  with the switches, the token field and the status; whoever has used the app on three days
  is told once how to lift Android's limit on Wi-Fi scans in the developer options. Nothing is
  sent from an emulator. New: `core/survey/`, `data/survey/`, `SurveyService.kt`,
  `ui/SurveyUi.kt`, `ic_survey.xml`, `ic_survey_off.xml`; `LocationSource` gained `satellite`,
  `hold` and `release`; new permissions `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`,
  `POST_NOTIFICATIONS`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`; `survey.db` is left out of
  backups. Tests: 191 → 255 (`SurveyRulesTest`, `SurveyFormatsTest`, `SurveyUploaderTest`).
- **2026-12-15** – The centre of the map is shown and the map got larger. Two dotted lines
  across the map point at its centre, the point the list is sorted around; they stop 14 dp
  short of it and are hidden in the placing mode. The POI pane went from 47 % of the screen
  (five rows, ten tiles in view) to three rows of equally tall tiles (274 dp, six in view),
  two on low screens, and the tiles' names from 14 sp to 17 sp. The tiles are now a grid whose
  rows share the pane's height instead of a flow of tiles of different heights. Only
  `ui/MainScreen.kt` changed (`CentreLines`, `PoiList`, `PoiTile`). Tests: still 255.
- **2026-12-15** – An app icon: a shop front with a striped awning and a check mark, on teal
  ([App icon](#app-icon)). `ic_launcher_background.xml` and `ic_launcher_foreground.xml`
  redrawn, new `ic_launcher_monochrome.xml` for themed icons; the template's ten WebP icons
  (`mipmap-mdpi` … `mipmap-xxxhdpi`) removed, as no supported device uses them.
- **2026-12-15** – The survey is on by default, can wait for Wi-Fi, and reminds. Recording of
  cell towers and Wi-Fi networks is now on from the start (`wifi` and `cells` default to
  true): BeaconDB needs no token, and the OpenCelliD token can be added later. The explanation
  shown once says so and its buttons became "OK" and "Do not record". New switch "Over Wi-Fi
  only" (setting `wifi_only`, off by default) under a new heading "Send" in the "GPS and
  survey" dialog: with it, nothing is sent unless the connection in use is a validated Wi-Fi
  or cable network; coming onto Wi-Fi is a new occasion to send (`SurveyController.onWifi`, a
  default-network callback; new permission `ACCESS_NETWORK_STATE`), and the status says when
  scans wait for Wi-Fi. The queue grew to 20 000 scans and a run to 200 batches, since scans
  may now wait for days. The suggestion about Android's Wi-Fi scan limit returns every 30
  days of use while the limit is on (`ThrottleHint.REMIND_AFTER_DAYS`; the setting
  `throttle_hint_answered` became `throttle_hint_day`), and its button opens the developer
  options at "Wi-Fi scan throttling" – or "About phone" at "Build number" – with the entry
  scrolled to and highlighted. Tests: 255 → 262 (`SurveyRulesTest`, new
  `ui/SurveyStatusLinesTest.kt`).
- **2026-12-15** – The markers of long untouched POIs have a yellow border on the map too, the
  same POIs as the tiles with one: a 2.5 dp ring inside the dark outline. Only `ui/MapPane.kt`
  changed (`markerBitmap`, `UNTOUCHED_BORDER_DP`). Tests: still 262.
- **2026-12-15** – A tag can be removed right from its row under "All tags" in the editor, with
  a cross like the one of the link rows; before, the only way was the bin icon in the dialog
  behind the row, which is still there. Removing a tag also closes the list of brands under the
  name. Changed: `TagList` in `ui/EditorScreen.kt`, `EditorSession.removeTag`. No new tests.
- **2026-12-15** – The user chooses for how long a checked POI stays green: 1, 3, 6 or 12 months,
  in the menu under "How long a POI stays green" (setting `fresh_months`). The default is now
  1 month; before, the limit was fixed at 60 days. Structures went from 360 days to 12 months,
  whatever is chosen. `CheckDate.needsCheck` and `CheckDate.untouchedYears` take the number of
  months; `OLD_AFTER_DAYS` and `STRUCTURE_OLD_AFTER_DAYS` are gone; `MainUiState.freshMonths`
  carries it to the map, the check mark and the editor. Checked on the emulator near the Rue des
  Lombards: each choice turned exactly the expected markers green, and it survived a restart.
  Tests: 262 → 263 (`PoiRulesTest`).
- **2026-12-15** – The keyboard no longer proposes a capital for every word of a name, only for
  the first one: `NameField` in `ui/EditorScreen.kt` uses `KeyboardCapitalization.Sentences`
  instead of `Words`. No new tests.
- **2026-12-15** – Lebanese and Moroccan among the cuisine chips of a restaurant; before, they
  were only in the full list behind "More…". A restaurant now gets 14 suggestions instead of 12,
  so none of the earlier ones had to go (`Cuisine.RESTAURANT_QUICK_PICK_COUNT`). "Auction house"
  (`amenity=auction_house`) among the types for a new POI, also found as "auctioneer",
  "saleroom" and "salle des ventes". Tests: 263 → 265 (`CuisineTest`, `PoiTypesTest`).
- **2026-12-15** – The upload button becomes an update button while there is nothing to upload: a
  circular arrow that replaces the stored POIs of the area around the list centre with fresh
  ones. It uses the download that was there already (`MainViewModel.download`), which now says
  so when there is no list centre. Markers no longer open the editor while a download or an
  upload runs. Changed: `MapButtons` in `ui/MainScreen.kt`, `MainViewModel.openEditor`. No new
  tests; checked on the emulator.
- **2026-12-15** – Places for elderly people among the types for a new POI: "Senior facility",
  "Nursing home", "Retirement home" and "Assisted living", all `amenity=social_facility` with
  `social_facility:for=senior` and, except for the first, `social_facility=…`. POIs that are in
  OpenStreetMap already are labelled the same way instead of "Social facility". "Social facility"
  is no longer found as "care home" or "nursing home". New `PoiType.id`; changed
  `PoiLabel.type`, `PoiTypes.find`, `ui/TypeChooser.kt`. Checked on the emulator: the search for
  "senior", scrolling the whole list, and the editor of a new nursing home with its three tags
  (nothing was uploaded). Three new tests (`PoiTypesTest`, `PoiRulesTest`).
- **2026-12-15** – The permanent notification says how many Wi-Fi networks were seen today, and
  starts again at midnight ([The networks of the day](#the-networks-of-the-day)). `survey.db` is
  now version 2, with the table `wifi_today`. New `SurveyStore.wifiSeenOn`,
  `SurveyController.wifiToday` and `refreshWifiToday`; `SurveyService` listens for a new date
  and shows the notification's whole text when it is opened up. Three new tests
  (`SurveyNotificationTest`).
- **2026-12-15** – A completely different name makes the editor offer to remove the tags that
  describe the previous business (opening hours, website, phone, brand, Wikidata, …), each with a
  check box: in a box under the name, or in a dialog at "Save" if the box was not answered. See
  [A completely different name](#a-completely-different-name). New `core/osm/ObsoleteTags.kt`,
  `ui/ObsoleteTagsUi.kt`, `NsiIndex.isSameBrand`, `NsiText.words`,
  `EditorSession.obsoleteTags`. 18 new tests (`ObsoleteTagsTest`, `EditorSessionTest`).
- **2026-12-15** – The first start asks whether to send the survey to BeaconDB and OpenCelliD.
  The second half of the explanation is now a question with a switch, on to begin with, and one
  button, "Continue", instead of a statement with "OK" and "Do not record". The switch stands
  below the scrolling text, so it is always in view. Whoever answered the earlier version is not
  asked again. Changed: `SurveyIntroDialog` in `ui/SurveyUi.kt`; new
  `SurveyPrefs.introAnswered`. Three new tests (`SurveyStatusLinesTest`); checked on the
  emulator.
- **2026-12-15** – The list of POIs below the map is gone and the map fills the screen. Tapping a
  marker no longer opens the editor but a quick menu at the lower edge, with "Still here" (the
  check mark of the former tile) and "⋮" for the editor. The status bar, the spinner and the
  texts of the empty list became one status line over the map; messages appear above the menu.
  The panel of the placing mode has a fixed height of its own. The POI whose menu is open keeps
  its marker while it is within the radius. Turning the phone no longer sends the map back to
  where the app was started. Changed: `ui/MainScreen.kt` (`PoiMenu`, `StatusLine`; `PoiList`,
  `PoiTile`, `EmptyList` and `AreaStatusBar` removed), `MainUiState.selected`, `selectPoi`,
  `clearSelection`, `savedCenter` and `savedZoom` in `ui/MainViewModel.kt`, `onEmptyTap` in
  `MapCallbacks`, `keep` in `Repository.nearest`, the snackbar in `MainActivity.kt`. No new
  tests; checked on the emulator.
- **2026-12-15** – The choices for how long a checked POI stays green are now 60 days, 6 months
  and 12 months, and the default is 60 days again; 1 and 3 months are gone. The number of months
  became the enum `FreshFor` (in `core/osm/CheckDate.kt`), `MainUiState.freshMonths` became
  `freshFor`, and the setting `fresh_months` became `fresh_for`; a choice made under the old name
  is not carried over. The number of tests is unchanged (`PoiRulesTest`). Checked on the emulator
  at two places in Paris: the expected markers were green with each choice, an arts centre last
  checked six months ago stayed green at 60 days, and the choice survived a restart.
- **2026-12-15** – The app suggests uploading when more than 50 POIs have pending edits or the
  oldest edit is more than 2 hours old: a yellow status line whose tap opens the upload dialog
  ([Suggesting the upload](#suggesting-the-upload)). And "Upload" in that dialog now also sends
  the survey's waiting scans at once, unless "Over Wi-Fi only" is on and the phone is not on
  Wi-Fi. New `core/osm/UploadReminder.kt`, `PoiStore.oldestEditAt`, `MainUiState.oldestEditAt`;
  `MainViewModel.upload` calls `SurveyController.uploadIfDue`. Four new tests
  (`UploadReminderTest`); the suggestion was checked on the emulator.
- **2026-12-15** – An edit is compared with the server in the background after every change, and
  conflicts are no longer decided silently. Before, the user's value replaced whatever somebody
  else had entered for the same tag, and after a download in between not even the server
  objected. Now the user chooses, "Keep mine" or "Take theirs", and the edit is not uploaded
  before that; everything else is merged without a word. See
  [When somebody else changes the same POI](#when-somebody-else-changes-the-same-poi). Areas
  downloaded more than 3 days ago are renewed without a tap, and the quick menu and the editor
  stay usable during a download. `stillthere.db` is now version 4 (`edit.base`). New
  `core/osm/EditMerge.kt`, `ui/ConflictDialog.kt`, `Repository.fetchCurrent`, `reconcile` and
  `resolve`, `PoiStore.putMerged`, `UploadResult.undecided`, `MainUiState.conflicts`;
  `Repository.saveTags`, `markDeleted` and `restoreEdit` take the POI as the user saw it;
  `TagDiff.rebase` and `ReplacedEdit` are gone; `AutoDownload.wanted` has `needed` in place of
  `missing`. 22 new tests (`EditMergeTest`, `UploaderTest`), one removed. Checked on the
  emulator against the live server, see [What has been verified](#what-has-been-verified);
  nothing was uploaded.
- **2026-12-15** – The quick menu's way to the editor is a button with a pencil and the words "Edit
  details", as large as "Still here", in place of the small "⋮". Both now stand below the text of
  the menu, or beside it when the phone is held sideways, see [Main screen](#main-screen).
  Changed: `PoiMenu` in `ui/MainScreen.kt`, split into `PoiMenuText` and `PoiMenuButtons`. No new
  tests; checked on the emulator in portrait and landscape, with the font at 130 %, and in the
  dark theme.
- **2026-12-15** – The quick menu of a POI closes as soon as the user drags or zooms the map, or
  taps "my location"; before, only a tap beside the markers closed it. Walking does not close it.
  See [Main screen](#main-screen). New `MapCallbacks.onUserGesture` in `ui/MapPane.kt`, which also
  listens for the mouse wheel; changed `MainViewModel.enableTracking`. No new tests; checked on
  the emulator.
- **2026-12-15** – Dragging or zooming the map so that a POI lies under the cross in the middle opens
  its quick menu, half a second after the map has come to rest; the map following the device does
  not. See [Main screen](#main-screen). New `core/osm/CrossTarget.kt`, `Geo.metersPerDp`,
  `MainViewModel.openUnderCross`. Three new tests (`CrossTargetTest`); checked on the emulator.
- **2026-12-15** – Larger text in the quick menu: the name 20 sp instead of 17, the other lines 16 sp
  instead of 12, the pencil 16 dp. With the phone held sideways the opening hours stand on the line
  of the distance. And the menu of a POI put under the cross opens after 250 ms instead of 500.
  Changed: `PoiMenuText` in `ui/MainScreen.kt`, `MainViewModel.CROSS_DELAY_MS`. No new tests;
  checked on the emulator in portrait and landscape, also with the font at 130 %.
- **2026-12-15** – Quick menu: the distance to the list centre is gone, and the type moved to the
  right end of the name's line. The opening hours are now always the second line, in landscape too.
  Changed: `PoiMenuText` in `ui/MainScreen.kt`. No new tests; builds.
- **2026-12-15** – The "Working days" dialog of the opening hours no longer has a "Public holidays"
  box; it has an "Open 24/7" button that sets the rule to `24/7`. A rule that already has `PH`
  keeps it. See [Opening hours](#opening-hours). New `OpeningHours.ALWAYS_OPEN`; changed
  `DaysDialog` in `ui/OpeningHoursEditor.kt`. No new tests; builds, unit tests pass, not yet
  checked on the emulator.
- **2026-12-15** – Reception desks (`amenity=reception_desk`) are no longer shown.
- **2026-12-15** – Moving the map opens the quick menu of the POI nearest to its centre (marker 1),
  wherever it lies in the listing radius; before, a marker had to cover the cross, and only from
  zoom 16 on. See [Main screen](#main-screen). `MainViewModel.openUnderCross` became
  `openNearestToCenter`, with `isFar`/`listRadius` shared with `refresh`; `core/osm/CrossTarget.kt`,
  `Geo.metersPerDp` and `CrossTargetTest` removed. Unit tests pass; checked on the emulator: a drag
  that left no marker under the cross opened "1. Crêperie Elo".
- **2026-12-15** – The quick menu opens by itself only for a POI whose marker is in view: the nearest
  to the centre among the markers on the visible map, and nothing when none is. Changed:
  `MapCallbacks.onUserMoved` now also gives the visible area (`BBox`), used by
  `MainViewModel.openNearestToCenter`. Unit tests pass; checked on the emulator: drags open the
  nearest marker in view ("1. Mobicity", "1. Samsoe"); zoomed in on an empty block, a drag opens nothing.
- **2026-12-15** – Licence: the app is under Apache-2.0 (`LICENSE`).
- **2026-12-15** – The AI button of the POI menu is hidden by default; a switch "Show the AI
  button on a POI" in the [menu](#menu-dialog) turns it on (`AiPrefs.showButton`).
- **2026-12-15** – The application id, `namespace` and Kotlin package are now
  `io.github.tbo47.stillthere` (was the template's `com.example.stilltherepoisurvey`). Installing
  it next to an older build gives a second app with its own login and database.
- **2026-12-16** – Opening hours read from a photo get English day codes even when the AI copies
  the sign's language (`Lu-Ve` → `Mo-Fr`). See [From a photo](#from-a-photo). New
  `core/hours/DayNames.kt`, called from `PoiExtractionNormalizer.cleanOpeningHours`; the image and
  OCR prompts and the Gemini Nano schema description now ask for English codes whatever the
  language of the sign. Tests: 323 → 330 (`DayNamesTest`). Not yet checked on a device.
- **2026-12-16** – A new restaurant, fast food, café or food court whose name contains
  "crêperie" gets `cuisine=crepe`, one with "bistro" or "bistrot" `cuisine=french`. See
  [From the name](#from-the-name). New `Cuisine.fromName`, `EditorSession.followName`. Tests:
  330 → 334 (`CuisineTest`, `EditorSessionTest`). Not yet checked on a device.
- **2026-12-16** – Share button next to the openstreetmap.org link at the bottom of the POI
  editor: Android share sheet with the object URL. See [POI editor](#poi-editor). New
  `shareLink` in `EditorScreen.kt`.
- **2026-12-16** – AI icon in the top bar of the editor while a POI is being added (shown when
  "Show the AI button on a POI" is on): it reads a sign and fills the form in, without saving. See
  [Adding](#adding). `AiScanUiState.poiKey` is now nullable (`null` = the editor's POI); new
  `MainViewModel.startAiScanInEditor`, `EditorSession.applyExtracted`, `AiReviewDialog(forEditor)`.
  Unit tests pass. Checked on the emulator: the icon shows on "New: Cafe", opens the camera, a
  photo with no text gives "Could not scan sign", and "Cancel" returns to the unchanged form. The
  review and "Fill in" after a successful read are not yet checked on a device.
- **2026-12-16** – Brand recognition: an object with the deprecated `shop=organic` now matches
  organic `shop` entries (`organic=only|yes`), and accepting replaces `shop=organic` with the
  entry's store type, e.g. `shop=supermarket` + `organic=only` for Bio C' Bon. Reported case:
  "Bio c' Bon" got no brand box because NSI files it under `shop=supermarket` only (matching was
  already case-insensitive). `shop=health_food` deliberately stays apart. Tests
  `BrandMatchTest.theDeprecatedShopOrganicFitsAnyOrganicShopAndIsReplaced`,
  `NsiTest.aShopTaggedWithTheDeprecatedShopOrganicIsRecognised`.
- **2026-12-16** – "Show the AI button on a POI" is now on by default (`AiPrefs.showButton`
  default and the `show_button` fallback `true`): the AI button of the quick menu and the AI icon
  of the editor of a new POI show without going to the menu. See [Menu dialog](#menu-dialog).
- **2026-12-16** – The AI icon is in the editor of every POI, not only of one being added. As
  before, it fills the form and stores nothing. See [AI icon in the editor](#ai-icon-in-the-editor).
- **2026-12-16** – The background GPS is switched back on at every start of the app
  (`SurveyController.appStarted()`, called from `MainActivity.onCreate` without saved state).
  Switched off from the corner button, the settings or the notification, it now stays off only
  until the app is next started; the note of the settings switch says so ("Off until the app is
  next started. …"). Removed on 2026-12-17.
- **2026-12-16** – The quick menu no longer has an "Edit details" button: a tap anywhere on the
  card outside its buttons, or swiping the card up by 40 dp, opens the editor. A handle at the top
  of the card hints at the swipe; the card follows the finger up and springs back. "Still here"
  takes the freed width; sideways, the buttons beside the text are 280 dp wide instead of 390.
  See [Main screen](#main-screen). Changed: `PoiMenu` and `PoiMenuButtons` in `ui/MainScreen.kt`
  (new `SwipeUpDistance`). iOS: a `.onTapGesture` and a `DragGesture` on the card, not a sheet.
  No new tests; checked on the emulator: a tap on the name and a swipe up (also one starting on
  "Still here") open the editor, a 70 px drag up or a drag down do not, neither moves the map,
  "Still here" still checks and unchecks, and the layout sideways.
- **2026-12-17** – A long press on the name in the quick menu copies the name (without its
  number) to the clipboard; Android shows its own confirmation. Nothing is copied for a POI
  without a name. See [Main screen](#main-screen). Changed: `PoiMenu` and `PoiMenuText` in
  `ui/MainScreen.kt` – the name's `combinedClickable` shares the card's `MutableInteractionSource`,
  so a tap on the name still opens the editor and ripples the whole card. iOS: a
  `.onLongPressGesture` (or a `.contextMenu` with "Copy") on the name setting
  `UIPasteboard.general.string`; iOS shows no confirmation of its own, so a short message or
  haptic is needed there. No new tests; checked on the emulator.
- **2026-12-17** – The GPS is a condition for using the app. After the login, a dialog that
  cannot be passed asks for the precise location permission and, if the phone's location is
  switched off, opens Android's location settings; it comes back when the location is switched
  off during use. Before, the app could be used without either by dragging the map. See
  [The GPS gate](#the-gps-gate). New: `data/GpsNeed.kt`, `ui/GpsGate.kt`, `GpsNeedTest`.
  `LocationSource.hasPermission` became `missing`, and the source listens only with the precise
  location allowed. Unit tests pass; checked on the emulator.
- **2026-12-17** – The kind of place can be changed. The editor shows the type and its tag at the
  top with a button "Change…" that opens the type chooser; types, brands and typed tags work as
  for a new POI. The object stays, the type's tags are exchanged, a closed place opens again, and
  the box about the previous business's tags now also comes after a change of type, with the name
  and what only fits the old type among its rows. A wrong pick is taken back by the next one. See
  [Changing the kind of place](#changing-the-kind-of-place). New: `core/types/TypeChange.kt`,
  `ObsoleteTags.findOfType`, `EditorSession.changeType`, `TypePick`, `ObsoleteReason`;
  `PendingSuggestion` holds the `NsiItem`; `TypeChooser` has `onPickBrand` and `backDescription`.
  The changeset comment says "changed the type of 1 POI (… → …)"; a closed place with a new tenant
  used to count as "open again". Fixed: a brand picked while typing a name left
  `healthcare=pharmacy` on what was no pharmacy any more. Tests: 338 → 367 (`TypeChangeTest`, more
  in `ObsoleteTagsTest`, `EditorSessionTest`, `PoiRulesTest`, `NsiTest`). Checked on the emulator.
- **2026-12-17** – Privacy policy for the Play Store listing: `PRIVACY.md` at the top of the
  repository, to be linked from Play Console as
  `https://github.com/tbo47/stillthere/blob/main/PRIVACY.md`. It lists the permissions, what is
  stored on the phone and every service data goes to (OpenStreetMap, the tile servers, BeaconDB,
  OpenCelliD, websites behind QR codes, ML Kit metrics, Anthropic). Keep it in step when the app
  starts sending data anywhere new. No link to it inside the app yet.
- **2026-12-17** – No login screen any more: the app opens on the map without an account, and the
  login is offered in the upload dialog and the menu (`LoginOffer`, with "Log in", "Create an
  account" and the small print), as Google Play's review cannot create accounts. Downloads,
  edits and the survey work without one; the upload reminder shows without one too. A refused
  login (401/403) at upload forgets it and keeps the edits, with a long snackbar. The upload
  dialog's comment survives a recreated activity. Removed: `ui/LoginScreen.kt`,
  `MainViewModel.needsLogin`, `lookingAround`, `lookAround`, the `active` parameter of
  `rememberGpsGate`, the login condition of `AutoDownload`. See [Logging in](#logging-in).
  Unit tests pass; checked on the emulator.
- **2026-12-17** – `PRIVACY.md` no longer says the AI reader is off by default: the AI button is
  shown by default (since 2026-12-16), but no photo is read or sent until the user taps it,
  chooses a method and takes one. No change in the app.
- **2026-12-17** – First run against the real OSM sandbox, without an account: download, a refused
  upload and the way to the login page work. A login that succeeds and an accepted upload are still
  open; the steps are listed under [What has been verified](#what-has-been-verified). Added the
  warning about mixing sandbox and live builds. No change in the app.
- **2026-12-17** – No GPS in the background any more: the GPS and the survey run only while the app
  is on screen. Removed: `SurveyService`, its notification, the permissions `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_LOCATION` and `POST_NOTIFICATIONS` (and with them the declaration in Play
  Console), `LocationSource.hold` and `release`, the switch "GPS in the background",
  `SurveyNotificationTest`. `SurveyController` now runs the `SurveyCollector` itself between
  `appVisible` and `appHidden`. The button on the map pauses the recording until the app is next
  started, and is not there when nothing is to be recorded; the setting `background` became
  `paused`. The explanation at the first start is now only the question about BeaconDB and
  OpenCelliD, the menu entry is called "Cell towers and Wi-Fi", and the number of networks seen
  today moved from the notification to its status lines. `PRIVACY.md` and `README.md` follow. See
  [Survey](#survey). Unit tests pass (366); checked on the emulator.
- **2026-12-22** – "Nail salon" among the types for a new POI and for "Change…": `shop=beauty` +
  `beauty=nails`, also found as "manicure", "pedicure", "manucure", "onglerie" and "ongles"
  ([What kind of place](#what-kind-of-place)). A beauty salon on the map whose `beauty` is `nails`
  alone is labelled "Nail salon" everywhere ([Labels](#labels)), and `beauty` now goes with
  `shop=beauty` when the kind of place is changed. "Beauty salon" is no longer found as "nails" or
  "manicure". Changed: the list in `core/types/PoiTypes.kt` (338 types), `PoiLabel.type`. Tests:
  366 → 368 (`PoiTypesTest`, `PoiRulesTest`, more in `TypeChangeTest`). Checked on the emulator:
  the search for "manucure" and the editor of a new nail salon with its two tags (nothing was
  uploaded).
- **2026-12-22** – The build works again with entries of name-suggestion-index that have no `id`
  yet. That day's download had twelve, one of them a bank, and `tools/build_nsi.py` stopped at the
  template that makes cash machines out of banks (`KeyError: 'id'`), so nothing could be built.
  Such an entry now matches no `templateInclude` / `templateExclude` pattern
  ([Bundled data](#bundled-data)). No change in the app.
- **2026-12-22** – The release APK can be built on GitHub: `.github/workflows/apk.yml` builds and
  signs it, and a tag `v<versionName>` publishes it as a GitHub release for testers. For that,
  `app/build.gradle.kts` signs a release when the properties `signing.storeFile`,
  `signing.storePassword`, `signing.keyAlias` and `signing.keyPassword` are given; without them
  nothing changes. See [Releases on GitHub](#releases-on-github). No change in the app. Checked
  on the Mac with a throwaway key: signed with the properties, unsigned without. The workflow
  itself has not run yet: it needs the variable and the secrets first.
- **2026-12-22** – The street map comes from OpenFreeMap instead of the tile servers of
  OpenStreetMap: vector tiles drawn with OpenFreeMap's "Bright" style, of which the app bundles a
  copy (`app/src/main/assets/map/bright.json`). Aerial imagery is now a layer added in code, and
  the street map is hidden while it shows. The attribution on the map reads "OpenFreeMap ©
  OpenMapTiles Data from OpenStreetMap"; the credits in the menu, `PRIVACY.md` and `README.md`
  follow. The camera is kept off whole zoom levels, and the app's map layers are called
  `stillthere-…`: see [Map](#map) for both. House numbers are no longer on the map. Changed:
  `ui/MapPane.kt`, the name of a constant in `ui/MainScreen.kt`, the credits in `ui/Dialogs.kt`,
  comments in `StillThereApp.kt`. No unit test covers the map; checked on the emulator, see the
  end of [What has been verified](#what-has-been-verified).
- **2026-12-22** – A name the AI scanner reads in capitals is shown in the review in ordinary
  capitalisation: `PHARMACIE DE L'EGLISE` becomes "Pharmacie de l’Église". A name the brand index
  knows gets the index's spelling ("IKEA", "Lidl", "Crédit Agricole"); acronyms without a vowel,
  Roman numerals and words with a digit stay; link words and articles inside a phrase are small;
  in France accents come back from a list of 396 words, the apostrophe becomes `’`, and a lone
  `A` is `à`. A name with a single small letter is not touched, and neither is what the user
  types in the review. See [A name read in capitals](#a-name-read-in-capitals). New:
  `core/ai/SignName.kt`, `NsiIndex.spelling`, `NsiText.unaccented`, called from
  `MainViewModel.onAiPhotoCaptured`; the prompts are unchanged. Tests: 368 → 387 (`SignNameTest`,
  one each in `BrandMatchTest` and `NsiTest`). Checked on the emulator with the OCR method; not
  with Gemini Nano or Claude.
- **2026-12-22** – Opening hours read from a photo are put into `opening_hours` syntax before
  they are shown and stored. The models had returned `Mo-Sa 11h-13h/14h-19h` and
  `Mo-Fr 12h-15h; 18h-22h; Week End 18h-22h`; these now become `Mo-Sa 11:00-13:00,14:00-19:00`
  and `Mo-Fr 12:00-15:00,18:00-22:00; Sa,Su 18:00-22:00`. Times in the usual spellings (`11h`,
  `9h30`, `9.30`, `5pm`, `9-18`) become `hh:mm`, the ranges of the same days are joined by a
  comma, times without days continue the rule before them, "week-end" and "tous les jours" become
  days, "du lundi au vendredi de 9h à 12h" is read, and a part that is not understood stays as
  written. Both prompts and the description in Gemini Nano's schema now spell out the syntax.
  The review says "Parsed cleanly" only when every rule can be read, no longer when one can. See
  [From a photo](#from-a-photo). New: `core/hours/SignHours.kt`,
  `PoiExtractionPrompt.OPENING_HOURS_RULE`; changed: `PoiExtractionNormalizer.cleanOpeningHours`,
  `ExtractedPoiSchema`, `AiReviewDialog`. Tests: 387 → 405 (`SignHoursTest`, two in
  `PoiScanResultTest`). Builds and unit tests pass; not checked on a device, and not with Gemini
  Nano or Claude.
- **2026-12-25** – Update check in the APK published on GitHub: when the app comes on screen it
  asks GitHub, at most once a day, for the latest release, and offers a newer one in a dialog
  ("Later" / "Download", which opens the APK's address in the browser) and in a line of the menu.
  No other build has it: the code is in `app/src/updateCheck/`, which a release only gets with
  `-Pupdate.github=owner/name` (the workflow passes it), and `app/src/noUpdateCheck/` holds empty
  stand-ins. The bundle for Google Play was checked to contain none of it. See
  [Update check](#update-check). New: `core/update/AppUpdate.kt`, `data/Updates.kt`,
  `ui/UpdateUi.kt`, `BuildConfig.UPDATE_REPO`, `AppContainer.updates`; `PRIVACY.md` names GitHub.
  Tests: 405 → 428 (`AppUpdateTest`, `UpdatesTest`, in `app/src/testDebug/`). Checked on the
  emulator against the release v0.3.
- **2026-12-26** – House numbers on the street map, and the names of the listed POIs beside
  their markers. The style in the app is no longer an unchanged copy of OpenFreeMap's "Bright":
  its layers for shops, restaurants and the like are taken out and a layer for house numbers
  is put in (new `tools/build_map_style.py`, run by hand, which makes `map/bright.json` from
  the style as it is served). The names are a layer the app adds, with a source of its own:
  below the marker or else above, right or left of it, left out where nothing is free; a tap
  on a name is a tap on its marker. Lettering now keeps clear of the markers, the street map's
  too. The menu says that the style was changed. See [Map](#map). New: `PoiLabel.onMap`;
  changed: `ui/MapPane.kt`, `ui/Dialogs.kt`. Tests: 428 → 429 (`PoiRulesTest`). Checked on the
  emulator; not while walking, and not on a phone.
- **2026-12-26** – The main screen works like Google Maps. Every POI in view has a marker, a
  dot without a number, with its name to its left where there is room; a tap on a dot or a name
  selects the POI, which then has a red pin and a red name; a sheet comes up with its preview
  and a handle, and pulling it up – or a tap on the handle, on "Edit", or on the preview –
  opens the editor on the same sheet. Gone: the twelve numbered markers around the centre, the
  two dotted centre lines, the quick menu that opened by itself for the POI nearest to the
  centre and closed with any gesture, and the editor as a screen of its own. Up to 400 POIs
  are read for the area in view and half as much around it, and "Zoom in to see all the POIs."
  says when that was not enough. The selection stays while the map is moved. Unsaved changes
  are not lost to a swipe: the sheet springs back and asks. See [Main screen](#main-screen)
  and [Map](#map). New: `core/sheet/PoiSheet.kt`, `PoiStore.nearestIn`, `Repository.inView`
  and `shownPoi`, `Geo.nearness` and `reaches`, `BBox.center` and `grown`,
  `MainViewModel.selectPoi`, `clearSelection` and `closeEditorOrAsk`, `MapHolder.reveal`,
  `EditorOverlays`. Removed: `PoiStore.poisIn`, `Repository.nearest` and `NearbyPoi`,
  `MainViewModel.openNearestToCenter`, `CentreLines` and `PoiMenu` in `ui/MainScreen.kt`,
  `MapCallbacks.onUserGesture`. Tests: 429 → 440 (`PoiSheetTest`, `OsmXmlTest`). Checked on
  the emulator, also held sideways; not with a screen reader and not on a phone.
- **2026-12-26** – "+" and "my location" change places on the map: "+" is now the last button
  of the column at the top right, under the layer switch, and "my location" stands alone at
  the bottom right, where it rides on the sheet and stays while a position is chosen. Nothing
  else about the two changes. See [Main screen](#main-screen). `MapButtons` no longer holds
  "my location"; new `MyLocationButton` in `ui/MainScreen.kt`. Checked on the emulator, not
  held sideways.
- **2026-12-26** – The name under the icon is "Still There" instead of "Still There – POI
  survey", which a launcher cut to "Still There – …". See [App icon](#app-icon). Changed:
  `app_name` in `res/values/strings.xml`; nothing else, and the name sent to servers
  (`StillThere`) is as before. Checked in the app drawer of the emulator, not on a phone.
- **2026-12-26** – Nothing is asked at the first start any more except the location. The
  recording of cell towers and Wi-Fi networks is **off by default**; the dialog of the first
  start is gone, and somebody who uses the app often is invited instead: on the third day of
  use, then every thirty days of use while nothing is recorded, with a short text that names
  BeaconDB (the major Linux distributions) and OpenCelliD (open data). "Not now", or switching
  the recording off by hand, is good for thirty days of use; the suggestion about the Wi-Fi
  scan limit keeps three days away from that decision; neither dialog comes over something the
  user is doing. Installs that were asked at their first start keep their answer, and one that
  never answered stops recording. The menu says whether anything is recorded. See
  [What the app asks, and when](#what-the-app-asks-and-when), [The invitation](#the-invitation)
  and [Settings](#settings). The AI scanner was already on by default with its method chosen at
  first use; its dialog now helps with the Claude key: a note that the key is not the Claude
  app's subscription, "Get a key", "Paste", and a check of the key before it is stored. See
  [AI settings dialog](#ai-settings-dialog), which also says why there is no signing in with
  Claude. New: `SurveyInvite`, `SurveyPrefs.decidedDay`, `decided`, `invited` and
  `afterQuestionAtFirstStart`, `SurveyInviteDialog`, `surveyMenuLine`, the `mayAsk` of
  `SurveyHost`, `ClaudeClient.checkKey` and `KEYS_PAGE`, `KeyCheck`,
  `PoiAiExtractor.checkClaudeKey`, `MainViewModel.checkClaudeKey`. Removed:
  `SurveyIntroDialog`, `SurveyPrefs.introSeen` and `introAnswered`, the key `intro_seen`.
  Changed: `ThrottleHint.due` (`decidedOnDay`), `AiSettingsDialog` (`checkKey`). Tests: 440 →
  452 (`SurveyRulesTest`, `SurveyStatusLinesTest`, `ClaudeClientTest`). Checked on the
  emulator; not with a key that Anthropic accepts, and not on a phone.
- **2026-12-26** – The markers show what kind of place a POI is, with the icons of CoMaps: a
  fork and knife for a restaurant, a T-shirt for a clothes shop, instead of a plain dot. What
  the fill of the dot said, the ring around the icon says now: white = needs checking, light
  green = checked, grey = closed, yellow = not edited for years; a closed POI's icon is grey as
  well, and a POI CoMaps has no icon for has an empty disc. The icons and the choice of one for
  a tag are taken from a copy of CoMaps (revision f426279 of 2026-12-26) by a script and
  carried as one file of outlines, 305 icons and 567 rules; nothing is fetched and no SVG is
  read in the app. See [POI icons](#poi-icons) and [Map](#map). New: `core/icons/PoiIcons.kt`,
  `tools/build_poi_icons.py`, the asset `map/poi_icons.json`, `MarkerLook`, `MapHolder.draw`,
  `MARKER_DISC_DP`, `MARKER_RING_DP`, `MARKER_OUTLINE_DP`, `MARKER_PLAIN`, `MARKER_CLOSED`, a
  line of credit in the menu. Changed: `markerBitmap`; a marker is 23.5 dp wide instead of 18;
  `MARKER_SMALL_SCALE` 0.45 → 0.35, so that markers far out are as small as the dots were;
  `NAME_OFFSET_EM` 1.4 → 1.6; the markers wait for the icons to be read. Removed:
  `UNTOUCHED_BORDER_DP`. The pin is as it was. Tests: 452 → 466 (`PoiIconsTest`). Checked on
  the emulator, not on a phone. The screenshots in `screenshots/` still showed the old markers;
  they were taken again on 2026-12-27 (below).
- **2026-12-26** – An Instagram profile is stored as the account name alone:
  `contact:instagram=le_troquet` instead of
  `contact:instagram=https://www.instagram.com/le_troquet`. This holds for a scanned QR code and
  for an Instagram address the AI sign scanner reads. The dialog shows the name, "Open in the
  browser" opens the profile as before, and scanning the profile of a POI that holds its address
  offers to replace the address by the name. The key is chosen as before (`instagram` only on an
  object that has that key and not `contact:instagram`), and the other networks still store
  whole addresses. See [Kinds of link](#kinds-of-link) and [Adding the link](#adding-the-link).
  Changed: `Links.profile` (Instagram), `Links.propose` (`LinkProposal.url` is an address also
  where the value is none: Instagram, WhatsApp). Tests: 466 → 468 (`LinksTest`). Not checked on
  the emulator: only the value changed, the dialog and the row are as they were.
- **2026-12-26** – In the review of the AI scanner a tap on a checkbox takes the keyboard away,
  and a tap on a field brings it back: before, the keyboard stayed up once a field had been
  tapped, and the dialog kept only the room above it. See
  [AI icon in the editor](#ai-icon-in-the-editor).
  Changed: `ExtractedFieldRow` in `ui/AiScanUi.kt` (clears the focus before it passes the tick
  on). No new tests: nothing but the dialog changed. Checked on the emulator, not on a phone.
- **2026-12-26** – When the app comes back on screen – from another app, or with the phone
  unlocked – the map goes to where the device is and follows it again, as after a tap on "my
  location". Before, a map that had been dragged stayed where it was left. Not while a
  position is being chosen with the pin, and not when the phone is only turned. See
  [Main screen](#main-screen). New: `MainViewModel.onLeftScreen` and `onBackOnScreen`,
  `MainActivity.onStart` and `onStop`. No new tests: the rule is two lines in the view model,
  which has no unit tests. Checked on the emulator, not on a phone.
- **2026-12-27** – Days of the year in the opening hours. The "Working days" dialog offers, under
  the weekdays, the days a notice on the door is likely to name – 24, 25 and 31 December and
  1 January everywhere, 1 May and 14 July in France, 4 July and Thanksgiving in the United
  States – each from a month before it until two weeks after it. A tap leads to the two time
  dialogs, so the day can be closed (`Dec 25 off`) or have hours of its own
  (`Dec 24 09:00-16:00`); the rule holds for every year, and the dialogs say so. Such a rule is
  now read from a tag and shown as a row with editable times, where it was text "kept as
  written". Days of the year are always written after the other rules, and `24/7` is written
  `Mo-Su 00:00-24:00` when another rule stands beside it. See [Opening hours](#opening-hours)
  and [Days of the year](#days-of-the-year). New: `core/hours/HolidayDays.kt`; `DateRule`,
  `YearDay`, `DateOfYear`, `NthWeekday`, `TimedRule` and `formatYearDay` in
  `core/hours/OpeningHours.kt`; `EditorSession.offeredYearDays`. Changed: `OpeningHours.format`
  and `parse`, the dialogs and the row in `ui/OpeningHoursEditor.kt`, the line about clean
  parsing of `AiReviewDialog` in `ui/AiScanUi.kt`. Tests: `HolidayDaysTest`, more in `OpeningHoursTest`.
  The syntax and the effect of the order were checked with opening_hours.js. Checked on the
  emulator, with its clock and position moved for the American days; not on a phone.
- **2026-12-27** – The screenshots in `screenshots/`, which the README and the store listing
  use, are taken again, all 24: the same eight scenes as before (a POI selected, "Still here",
  the editor, the "Working days" dialog, choosing a position, the kind of place, name
  suggestions, the upload dialog) for a phone (1080 × 1920 px), a 7-inch tablet
  (`tablet_7inch/`, 1080 × 1920 px at 288 dpi, 600 dp wide) and a 10-inch tablet held sideways
  (`tablet_10inch/`, 2560 × 1440 px at 288 dpi). They show the app as it is now: the icons on
  the markers, the pin and the sheet in place of the numbered markers and the card, the editor
  on the sheet, the days of the year in the "Working days" dialog. Made on a read-only copy of
  the emulator with a debug build of this day, the app's data cleared, at the BHV in Paris with
  OpenStreetMap's data of the day; five POIs are marked "Still here", no account is logged in
  and nothing was uploaded. PNG without an alpha channel, as Google Play asks. On the tablets
  the map is at the closer zoom that "+" followed by "Cancel" leaves, so that the names have
  room. The "Working days" picture shows 24, 25 and 31 December and 1 January because of the
  date it was made on; at another time of the year the dialog offers other days or none. Three
  alternative texts in `README.md` now describe what the pictures show. No code changed.
- **2026-12-27** – A link can be pasted. In the editor's section "Website and social media" a
  button "Paste link" stands beside "Scan QR code". It takes the web address the clipboard
  holds – alone, or the first one among other words, as "Share" writes it – and treats it like
  a scanned one: followed, tracking parameters cut off, the social network recognised, then
  "Add this link?". An Instagram link is therefore stored as `contact:instagram` with the
  account name, any other link as before. A clipboard without an address gives "No link to
  paste"; what it holds is neither shown nor sent. The clipboard is read at that tap only. See
  [Pasting a link](#pasting-a-link) and [Adding the link](#adding-the-link). New:
  `Links.pasted`, `LinkSource`, `ScanState.NothingToPaste`, `MainViewModel.linkPasted` and
  `followLink`, the `onPaste` of `LinksEditor`, the `onPasteLink` of `EditorScreen`, the
  drawable `ic_content_paste`. Changed: `ScanState.Checking` and `Found` (`source`),
  `EditorSession.useLinkInCode`, `MainViewModel.skipLinkCheck`, `LinkDialog` (icon and wording
  for a pasted link); `PRIVACY.md` and `README.md` name the button. Tests: 478 → 480
  (`LinksTest`). Checked on the emulator, not on a phone; see
  [What has been verified](#what-has-been-verified) for what was not seen.
- **2026-12-27** – The preview of a POI has a "QR" button where its "Edit" button was: the user
  found "Edit" confusing on the small panel. The editor still opens by a tap anywhere else on
  the preview, by its handle and by pulling it up. "QR" scans a code for the selected POI with
  the editor closed, and "Add" in the dialog stores the link at once as a pending edit, stamps
  the check date and says "Website added to …" or "Website of … replaced"; see
  [From the preview](#from-the-preview). New: `MainViewModel.previewScan`, `startQrScan`,
  `addScannedLink`, `endPreviewScan`; `PreviewScanHost` in `MainActivity.kt`; `onQr` in place of
  the button's `onMore` in `PoiPreviewButtons`. Changed: `qrScanned` and `skipLinkCheck` work on
  the scan of the preview when there is one. No new tests: the rules it uses (`Links`,
  `CheckDate.saved`, `EditMerge`) have theirs. Checked on the emulator, not on a phone. Also
  put right here: the editor's QR and AI buttons have been in its bottom bar, beside "Save",
  since version 0.4, where this document still had them in the top bar
  ([POI editor](#poi-editor), [Where it is offered](#where-it-is-offered-1)). Not redone: the
  screenshots `01_map` and `02_checked` of the three sets, and the README's text for the first,
  still show "Edit".
- **2026-12-28** – More tracking parameters are cut off a scanned or pasted link. The user asked
  for them to go, with the website link copied from a place's Instagram profile as the example
  (`?utm_source=ig&utm_medium=social&utm_content=link_in_bio&fbclid=…`). That link was already
  stored without them: every `utm_` name and `fbclid` have been removed from a scanned link
  since the first version, and from a pasted one since "Paste link" exists. A test now holds
  the example (with an invented click id), alone, among other words and behind a forwarder.
  What was missing was in the list: `core/links/TrackingParams.kt` grows from 151 to 210 names
  with what its two sources have added since – the campaign names of Piwik (`pk_source`…),
  `_hsmi`, the ad ids of Triple Whale, Northbeam, Billy Grace and others from the registry;
  `sfmc_id`, `sfmc_activityid`, `syclid`, `ref_src`, `ref_url` from Brave's list – and the four
  that name the reader of a newsletter (`mkt_tok`, `ck_subscriber_id`, `h_sid`, `h_slt`). Five
  names of the registry are left out on purpose (`pp`, `kb`, `cid`, `sid`, `adid`). Brave's
  list has moved to `brave-lists/query-filter.json`; the sources and how to update are in
  [What a code may hold](#what-a-code-may-hold). No rule changed: names are compared exactly as
  before, and a value typed under "All tags" is still stored as written. Tests: 480 → 481
  (`LinksTest`). Unit tests only; not tried on the emulator or on a phone.
- **2026-12-28** – The "my location" button also ends the selection: the red pin goes and the
  sheet with it, while the map goes to the device and follows it as before. The user asked for
  it; until now the selected POI stayed, with its preview over the map. An open editor closes
  too, and asks "Discard changes?" when it has changes, in which case the POI stays selected.
  Unchanged: coming back to the app recentres the map and keeps the selection, and in the
  placing mode the button only moves the map. See "Tracking" and "Selecting a POI" under
  [Main screen](#main-screen). New: `MainViewModel.onMyLocation`, which the button calls in
  place of `enableTracking`; `onBackOnScreen` still calls `enableTracking`. No new tests (the
  view model has none); checked on the emulator, also held sideways, not on a phone; see
  [What has been verified](#what-has-been-verified).
- **2026-12-28** – The house numbers are the app's own, and written to be seen. The user asked
  for them to stand out more, "important to locate stores in crowded cities", and named a café
  in Paris around which the map showed none although OpenStreetMap has them. Two causes. The
  tiles of the street map hold one of each number per tile where addresses do not name their
  street, as in Paris: 9 of the 93 addresses within 120 m of that café. And what was there was
  small and pale. Now the numbers come with the download of the POIs
  ([House numbers](#house-numbers)): every object with `addr:housenumber` that is not a POI,
  every address once, stored in a new table (schema version 5; stored areas count as old after
  the update and are fetched again by themselves). The map writes them bold, dark brown, 11 to
  15 px, from zoom 16.5, on aerial imagery too, and a number steps aside by up to 13 dp when a
  marker or a name stands on its place ("The house numbers" under [Map](#map)). The style's
  own layer for house numbers, in the asset since 2026-12-26, is gone, and
  `tools/build_map_style.py` no longer puts one in. New: `core/osm/HouseNumber.kt`,
  `HouseNumberTest.kt`, `PoiStore.houseNumbersIn`, `Repository.houseNumbers`,
  `MainUiState.houseNumbers`, `MapHolder.numberLayer`. Changed: `Repository.download`,
  `PoiStore.replaceArea` and `clearDownloads`, `MainViewModel.refresh` and `see`, `MapPane`,
  the asset `map/bright.json` (116 layers). Tests: 481 → 496. Checked on the emulator in Paris
  and Berlin, see [What has been verified](#what-has-been-verified); not on a phone. Not
  redone: the screenshots in `screenshots/`, which show the map with the old numbers.
