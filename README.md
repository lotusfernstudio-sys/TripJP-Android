# TripJP (Android)

Source code of **TripJP** for Android, published by LotusFern under the GNU GPL v3.

TripJP reads the balance and trip history of Japanese transit IC cards (FeliCa cards such as Suica, PASMO and ICOCA) with your phone's NFC. Everything runs on the phone: no account, no ads, no data collected.

Not an official app of any transit operator. Card names are trademarks of their respective owners.

## Build

Requirements: JDK 17–21 and the Android SDK (platform 36).

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. Release builds read signing details from a `keystore.properties` file that is not part of this repository.

## Licence

- Code: [GPL-3.0](LICENSE).
- Third-party code and data (station database, name data and others): see [NOTICE-THIRD-PARTY.md](NOTICE-THIRD-PARTY.md).
- "TripJP" is the name of LotusFern's official app. If you publish a modified version, please use a different name and icon so users can tell them apart.

## Contributions

This repository publishes the source for licence compliance. Pull requests are not accepted.

## Privacy

See [docs/privacy-policy.md](docs/privacy-policy.md).
