<p align="center">
  <a href="https://tbo47.github.io/"><img src="https://img.shields.io/badge/created_by-tbo47-blue.svg" alt="Created by tbo47"></a>
</p>

# Still There

An Android app to keep the shops, restaurants or cafes on
[OpenStreetMap](https://www.openstreetmap.org) up to date while walking down a street.

It can use AI to save typing: I take a photo of the signs on a shop's front door, or of a menu,
and the app reads the name, website, phone number and opening hours from it. I check the result
before it is saved.

## Screenshots

| Tap a marker to see the place | “Still here” confirms it | Edit name, cuisine and more | Opening hours in a few taps |
|:---:|:---:|:---:|:---:|
| <img src="screenshots/01_map.png" width="200" alt="Map with an icon for every place, a red pin on the clothes shop Free'P'Star, and below it a sheet with its opening hours and the buttons Still here, Edit and AI"> | <img src="screenshots/02_checked.png" width="200" alt="The same sheet after tapping Still here: the button says Checked and the dot in the pin is green"> | <img src="screenshots/03_editor.png" width="200" alt="Editor of a crêperie with its name, cuisine choices and opening hours"> | <img src="screenshots/04_opening_hours.png" width="200" alt="Dialog to choose the working days, or one day of the year such as December 25"> |

| Add a missing place | Say what it is | Brand suggestions while typing | Upload everything at once |
|:---:|:---:|:---:|:---:|
| <img src="screenshots/05_add_poi.png" width="200" alt="Map with a red pin and the instruction to drag the map until the pin points at the place"> | <img src="screenshots/06_kind_of_place.png" width="200" alt="Searchable list of kinds of place, such as restaurant, cafe and bakery"> | <img src="screenshots/07_brand_suggestions.png" width="200" alt="Name field with Carref typed in and Carrefour brands suggested below"> | <img src="screenshots/08_upload.png" width="200" alt="Upload dialog with a changeset comment and the list of changed places"> |

## What it does

- Shows a map of where I am, with every nearby POI as a marker: the icon of its kind, a fork and knife for a restaurant, in a ring that turns green once the place has been checked.
- Confirms with two taps, marker and "Still here", that a POI is still there by updating its `check_date`.
- Edits opening hours, cuisine, name, and other tags.
- Suggests tags from the [name-suggestion-index](https://github.com/osmlab/name-suggestion-index) when I type a name.
- Scans the QR code on a door or table to add a website, menu or social-media link.
- Pastes a link I copied in another app, with "Paste link" in the editor: an Instagram link becomes `contact:instagram`, any other one the website or the menu.
- *Experimental:* uses AI to read the name, website, phone number and opening hours from a photo of a sign, door or menu. I tap the AI button next to "Still here", or the sparkle icon in the editor, and choose the first time how photos are read: on the phone, with Gemini Nano if the phone supports it or with text recognition; or, for harder signs, with Claude and my own Anthropic API key (the photo is then sent to Anthropic). The AI button can be hidden in the menu with the switch "Show the AI button on a POI".
- Adds a missing POI, moves one that is in the wrong place, and removes one that is gone.
- Stores edits on the phone and uploads them together in a single changeset when I ask.
- If I switch it on, records the cell towers and Wi-Fi networks along the way, while the app is on screen, for [BeaconDB](https://beacondb.net) and, with an access token, [OpenCelliD](https://opencellid.org).

It only edits tags, adds nodes, moves free-standing nodes and removes POIs. It never changes the shape of a way or a relation.

See [IMPLEMENTATION.md](IMPLEMENTATION.md) for build setup, design details and the rules the app follows.

## Credits

Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Street map by [OpenFreeMap](https://openfreemap.org) © [OpenMapTiles](https://www.openmaptiles.org/). POI icons from [CoMaps](https://www.comaps.app) (Apache-2.0). Full credits and licences are in [IMPLEMENTATION.md](IMPLEMENTATION.md#credits-and-licences).
