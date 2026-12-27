# Locus – fixed test location

Reports one fixed point (default: Kanpur Airport, 26.404301, 80.410103) through Android's
mock location provider. It applies to the whole phone, not to a single app, and apps can
detect that the location is a mock. It is not an app cloner.

Setup: Developer options → Select mock location app → Locus.

Build: `cd locus && ./gradlew assembleDebug`

Status: compiles; not yet tested on a device or emulator.
