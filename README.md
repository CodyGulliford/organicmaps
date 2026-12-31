# Dual Sport - Trail & Navigation

Offline Android map for riding. The launcher and Android Auto name is **Dual Sport**.

- Application ID: `app.organicmaps.custom`
- Shows roads, road names, location, speed, and tracks
- Map files are local MBTiles built from OpenStreetMap with the OpenMapTiles schema
- Privacy policy: https://github.com/CodyGulliford/organicmaps/blob/cursor/lean-maps-87e2/PRIVACY.md

Build a signed release with the upload keystore environment variables `ORGMAPS_UPLOAD_STORE_FILE`, `ORGMAPS_UPLOAD_STORE_PASSWORD`, `ORGMAPS_UPLOAD_KEY_ALIAS`, and `ORGMAPS_UPLOAD_KEY_PASSWORD`:

```bash
./gradlew :app:assembleRelease :app:bundleRelease
```
