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

The Firebase SDK, native Android lifecycle, biometric lock, screen shield, camera/microphone permissions, Android audio routing and Web browser permissions are platform adapters. They must implement the same contract; platform-specific code must not silently change shared field names or game state formats.

## Current parity boundary

Shared contracts, design tokens and four board-game engines are generated from one source. The Web application and Android application still have separate top-level screen implementations (HTML/CSS/JavaScript vs Jetpack Compose/Kotlin). Shared theme colors and shape tokens reduce visual drift, but a new screen or full layout feature is not yet a one-file change for both platforms. A unified Android WebView shell and native bridge is a separate migration that must preserve Google sign-in, secure screen, biometric lock, background call notifications and all existing Android functionality before it can replace the Compose screens.
