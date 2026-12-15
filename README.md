# Still There

An Android app to keep the shops, restaurants or cafes on
[OpenStreetMap](https://www.openstreetmap.org) up to date while walking down a street.

## What it does

- Shows a map of where I am, with the nearby POIs as numbered markers.
- Confirms with two taps, marker and "Still here", that a POI is still there by updating its `check_date`.
- Edits opening hours, cuisine, name, and other tags.
- Suggests tags from the [name-suggestion-index](https://github.com/osmlab/name-suggestion-index) when I type a name.
- Scans the QR code on a door or table to add a website, menu or social-media link.
- *Experimental, hidden by default:* uses AI to read the name, website, phone number and opening hours from a photo of a sign, door or menu. The AI runs on the phone if it is modern enough (Gemini Nano); otherwise, or for harder signs, I can use Claude by defining an Anthropic API key in the AI settings (the photo is then sent to Anthropic). To use it, open the menu (settings) and switch on "Show the AI button on a POI".
- Adds a missing POI, moves one that is in the wrong place, and removes one that is gone.
- Stores edits on the phone and uploads them together in a single changeset when I ask.
- Keeps the GPS running, also in the background, so the position is exact; and, unless I switch it off, records the cell towers and Wi-Fi networks along the way for [BeaconDB](https://beacondb.net) and, with an access token, [OpenCelliD](https://opencellid.org).

It only edits tags, adds nodes, moves free-standing nodes and removes POIs. It never changes the shape of a way or a relation.

See [IMPLEMENTATION.md](IMPLEMENTATION.md) for build setup, design details and the rules the app follows.

## Credits

Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Full credits and licences are in [IMPLEMENTATION.md](IMPLEMENTATION.md#credits-and-licences).
