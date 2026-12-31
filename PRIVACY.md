# Privacy policy

**Dual Sport - Trail & Navigation**  
Short name: Dual Sport  
Application ID: `app.organicmaps.custom`  
Developer: Cody Gulliford, Darwin, Australia  
Effective date: 31 December 2026

This policy describes what the Dual Sport Android app does with information. The app shows offline roads, your location, your speed, and tracks you record or import. It does not provide turn-by-turn routing, search, or accounts.

## Location

The app asks for precise location, and for approximate location because Android ties those permissions together. Location is used only on the phone to show your position, show your speed, move the map, and record a track when you start recording.

Location is not sent to the developer or to anyone else. The app does not upload your position, speed, or tracks.

While the app is showing your location, and while a track is recording, a foreground service keeps location running and shows a notification. The app does not ask for background location permission.

## Tracks, files, and settings

Recorded tracks, imported GPX files, downloaded map files, and settings such as the speedometer size are stored only on the phone, in the app’s private storage.

A track leaves the phone only if you export or share it yourself. The app then hands that GPX text to the share sheet or to the app you choose. The developer does not receive it.

## What the app does not do

There are no accounts, no ads, no analytics, and no crash-reporting service. The app does not include a third-party SDK that collects personal data for the developer.

The map is drawn with MapLibre Native. That library does not include telemetry. Map tiles are read from a map file already stored on the phone. The map does not download tiles from the internet while you ride.

## Network use

The app uses the network only when you choose to download an offline map region, when you open this privacy policy, or when you tap Open in Google Maps.

Map downloads come from the GitHub release for this app:

- `github.com`
- `release-assets.githubusercontent.com`, which GitHub uses to serve the file after the first request

Those servers can see your IP address and which file was requested. The developer does not receive your location as part of that download. After the file is saved, the map works with no signal.

Opening this policy loads the public policy page on `github.com`. GitHub can see your IP address and that the page was requested.

If you tap Open in Google Maps, the app hands the saved track’s start coordinates to Google Maps so Google Maps can show road directions. That hand-off happens only when you tap the button. Dual Sport does not send your live location to Google Maps. Google Maps then follows Google’s own terms. Track guidance inside Dual Sport stays on the phone and does not use a routing server.

## Android Auto

On Android Auto, the app shows the same map, location, speed, and tracks on the car display. Location is still read on the phone and is not sent by this app to the developer. Android Auto itself is provided by Google and follows Google’s own terms.

## Permissions

- **Precise location** and **approximate location**: show position and speed, and record tracks.
- **Internet** and **network state**: download a map region when you ask, and open this policy.
- **Foreground service** and **foreground service location**: keep location and track recording running with a visible notification, without background location permission.
- **Notifications**: show that location or recording is active.
- **Wake lock**: used by the system while the foreground service is running.
- **Wi-Fi state**: declared by the map library. The app does not use it to collect location.

## Children

The app is a riding map for a general audience. It is not directed at children, and it does not knowingly collect personal information from children.

## Deleting data

Delete a saved track in the app from Settings, then Saved tracks, then Delete. Uninstalling the app removes its tracks, imported files, downloaded maps, and settings from the phone. A GPX file you already exported or shared is outside the app, and you delete that copy yourself.

## Contact

Developer: Cody Gulliford, Darwin, Australia.  
Contact email: codygulliford5@gmail.com

## Changes

If this policy changes, the new version will be posted at this address with a new effective date.
