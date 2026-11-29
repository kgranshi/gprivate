# G Chat shared architecture

## Single sources of truth

- `shared/contract/gchat-contract.json` is the canonical contract for Firestore collection names, subcollections, call/message/game enums, limits and base design tokens.
- `shared/contract/gchat-contract.json` also owns the five built-in room theme palettes and common spacing/shape/control dimensions.
- `scripts/generate-shared-contract.mjs` generates:
  - `public/shared-contract.js` for the Web app
  - `public/design-tokens.css` for the Web design system, including shared color, spacing and shape variables
  - `app/src/main/java/com/example/shared/GChatRoomThemeTokens.kt` and `GChatLayoutTokens.kt` for Android's built-in theme colors and Compose shape dimensions
  - `app/src/main/java/com/example/shared/GChatContract.kt` for Android repositories
- `shared/games/*.html` is the canonical source for the shared HTML board engines. `scripts/sync-shared-games.mjs` copies the same source into the Web and Android asset locations.

## Change workflow

1. Edit the canonical file under `shared/`.
2. Run `node scripts/generate-shared-contract.mjs` and `node scripts/sync-shared-games.mjs`.
3. Commit generated outputs together with the source change.
4. CI rejects drift between generated Web/Android outputs.
5. Keep changes on the parity branch until Web checks, Android build/tests and two-device integration checks pass.

## Platform-specific adapters

The Firebase SDK, native Android lifecycle, Credential Manager Google sign-in handoff, biometric/app lock, screen shield, file chooser, camera/microphone permissions, Android audio routing and Web browser permissions are platform adapters. They must implement the same contract; platform-specific code must not silently change shared field names or game state formats.

## Current parity boundary

The authenticated Android app and browser now use the same hosted Web UI. Android retains its native Google Credential Manager sign-in bridge, biometric/app lock, screen shield, media picker and camera/microphone permission handling, then opens the same Web app URL as the browser. The Web login button can invoke the native Google sign-in flow when running inside the Android shell.

This means shared screen/layout/game behavior is changed in the Web UI once and is then used by both surfaces. Shared Firestore contracts, theme/layout tokens and four canonical game boards keep the data and board sources aligned. The previous Compose screens remain in source as a rollback reference, but are no longer the active authenticated UI path.

End-to-end browser↔APK validation is still required for Google token handoff, same-account/same-room chat and encrypted media, all games, voice/video calls, upload permissions, app lifecycle and background incoming-call/ringing behavior. The current WebView shell does not yet replace a dedicated native background-call notification/foreground-service path; do not claim that background call reliability is complete until it is implemented and tested.
