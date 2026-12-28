# Privacy policy – Still There – POI survey

*Last updated: 27 December 2026*

Still There – POI survey ("the app", package `io.github.tbo47.stillthere`) helps OpenStreetMap
contributors keep shops, restaurants and other places on the map up to date. It is an open-source
project: <https://github.com/tbo47/stillthere>.

The developer runs no server for the app. The app has no advertising, no analytics and no crash
reporting of its own, and the developer does not receive, sell or share any of your data. The
app sends data only to the services listed below, and only for the purpose given.

## What the app uses on your phone

| Permission | What it is used for |
|---|---|
| Precise location | Showing where you are on the map, downloading the places around you, and placing a new place where you stand. If you turn recording on, also recording which cell towers and Wi-Fi networks are heard where (see below). The app uses your location only while it is on screen, never in the background. |
| Wi-Fi and network state | Scanning for Wi-Fi networks for the survey, and checking whether you are on Wi-Fi for the "Over Wi-Fi only" setting. |
| Camera | Scanning a QR code on a shop's door or menu, and taking a photo of a sign for the optional AI reader. Asked for only when you first use one of these features. Pictures are not stored. |
| Internet | Talking to the services below. |

## What is stored on your phone

- Your OpenStreetMap login (an access token and your OpenStreetMap user name).
- The map data that was downloaded, and your edits until you upload them.
- Survey scans waiting to be sent: positions along your way, with the cell towers and Wi-Fi
  networks heard there. They are deleted once sent, and they are left out of Android backups.
- Settings, including an OpenCelliD access token or an Anthropic API key if you enter one.

Android's own backup may copy the app's settings and map data (not the survey scans) to your
Google account, as it does for most apps. Logging out removes the OpenStreetMap login.
Uninstalling the app, or clearing its storage in Android's settings, deletes all of it.

## Where data is sent

**OpenStreetMap** (openstreetmap.org, OpenStreetMap Foundation). You log in with your own
OpenStreetMap account. The app downloads map data for the area around you and, when you ask it
to, uploads your edits. Edits on OpenStreetMap are public and linked to your OpenStreetMap user
name, as with any OpenStreetMap editor. Your position is not uploaded, only the places you edit.
See the [OpenStreetMap Foundation privacy policy](https://osmfoundation.org/wiki/Privacy_Policy).

**Map tiles.** The street map comes from OpenFreeMap (tiles.openfreemap.org, run by Hyperknot
Software Kft. in Hungary and delivered through Cloudflare) and aerial imagery from Esri
(server.arcgisonline.com). Like any website, these servers see your IP address and which part
of the map is shown. See the [OpenFreeMap privacy policy](https://openfreemap.org/privacy/).

**BeaconDB and OpenCelliD** (only if recording is on. It is off until you turn it on, in the
menu under "Cell towers and Wi-Fi" or when the app invites you to after some days of use, and
you can turn it off again in the same place). The app records only while it is on
screen. It sends GPS positions along your way together with the cell towers and Wi-Fi networks heard there, to
[BeaconDB](https://beacondb.net) and, if you entered your own OpenCelliD access token, to
[OpenCelliD](https://opencellid.org). These are public databases that let other devices find
their position without GPS. No name, account or device identifier is sent to BeaconDB; OpenCelliD
receives your own access token, which belongs to your OpenCelliD account. Hidden Wi-Fi networks and
networks whose name ends in "_nomap" are never recorded.

**Websites in QR codes and pasted links.** When you scan a QR code, or paste a link with the
"Paste link" button, the app asks the web server the link points to
where the link leads (a request for headers only), so that the final address can be stored. That
server sees your IP address. The app reads the clipboard only at the moment you tap "Paste link";
if it holds no web address, nothing from it is stored or sent.

**GitHub** (only if you installed the app from its GitHub page; the version from Google Play does
not do this). When you open the app, at most once a day, it asks GitHub (api.github.com, GitHub,
Inc.) whether a newer version has been published. Like any website, GitHub sees your IP address,
and the request names the app and its version. Nothing else is sent, and no GitHub account is
needed. If you then choose "Download", your browser opens the new version's file on github.com.
See the [GitHub privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

**Reading signs with AI (optional).** The app shows an AI button on each place; you can hide it in
the app's menu. No photo is read or sent until you tap the button, choose one of the methods below
(the app asks the first time) and take a photo of a sign:

- With the on-device methods (Gemini Nano, ML Kit text recognition), the photo is processed on
  your phone and is not sent anywhere. Google's ML Kit sends Google technical usage metrics
  (such as device model, Android version, app version, response times and error codes) for
  diagnostics, but not the photo or the text read from it. See
  [ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure).
- With the "Claude (Anthropic API)" method, which you have to choose and set up with your own
  Anthropic API key, the photo is sent to Anthropic to read the details from it. When you save
  the key, the app asks Anthropic once whether it is valid; no photo goes with that. See
  [Anthropic's privacy policy](https://www.anthropic.com/legal/privacy).

The app never sends your contacts, phone number, files or photos you did not take in the app.
All connections use HTTPS.

## Deleting your account and data

The app has no account of its own and the developer keeps no data about you, so there is nothing
held by the developer to delete. Your data is in the following places, and you can delete it
yourself:

- **On your phone.** "Log out" in the app's settings removes your OpenStreetMap login from the
  phone. Clearing the app's storage in Android's settings, or uninstalling the app, deletes
  everything the app stored: login, map data, edits not yet uploaded, survey scans waiting to be
  sent and settings (including an OpenCelliD token or Anthropic API key).
- **The app's access to your OpenStreetMap account.** Logging out does not withdraw the access
  you granted. To do that, revoke "Still There" in your OpenStreetMap settings under
  [OAuth 2 applications](https://www.openstreetmap.org/oauth2/authorized_applications).
- **Your OpenStreetMap account.** It is an account with the OpenStreetMap Foundation, not with
  this app. You can delete it on openstreetmap.org under
  [My Settings → Delete Account](https://www.openstreetmap.org/account/deletion). As with any
  OpenStreetMap editor, the map edits you uploaded stay on OpenStreetMap after the account is
  deleted, shown under an anonymous name instead of your user name; see the
  [OpenStreetMap Foundation privacy policy](https://osmfoundation.org/wiki/Privacy_Policy).
- **Survey data sent to BeaconDB.** It is sent without any name, account or device identifier,
  so it cannot be linked back to you or picked out for deletion.
- **OpenCelliD and Anthropic.** Data sent with your own OpenCelliD token or Anthropic API key
  belongs to your account with that service; ask that service to delete it.

If you have a question or a request about deleting your data, open an issue at
<https://github.com/tbo47/stillthere/issues>.

## Children

The app is not directed at children under 13.

## Changes

Changes to this policy will be published on this page, with a new date at the top.

## Contact

Questions or requests about this policy: open an issue at
<https://github.com/tbo47/stillthere/issues>.
