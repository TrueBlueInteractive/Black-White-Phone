# Contributing

Black&White Phone is open source under the [Mozilla Public License 2.0](LICENSE). Bug reports, fixes and translations are welcome.

## Before you start

For anything larger than a fix, open an issue first, so the change can be agreed before you write it.

The app is small and quiet on purpose. [PRODUCT.md](PRODUCT.md) says what it is for, and [DESIGN.md](DESIGN.md) says how it looks and reads. Changes that add accounts, advertising, analytics or tracking are out of scope.

## Build and test

Android needs JDK 17 and Android SDK 36:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Device tests are in `app/src/androidTest`; its [README](app/src/androidTest/README.md) explains how to run them. The iPhone app is in `ios/`; see its [README](ios/README.md).

## Pull requests

- Keep each pull request to one change, with the tests that cover it.
- Keep the unit tests and lint passing.
- Start new Kotlin and Swift files with the license header the existing files use.

## License of contributions

By submitting a contribution you agree that it is licensed under the Mozilla Public License 2.0, and you confirm that you wrote it or have the right to submit it.

## Security

Report vulnerabilities privately. [SECURITY.md](SECURITY.md) says how.
