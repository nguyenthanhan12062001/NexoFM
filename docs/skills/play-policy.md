---
name: play-policy
description: >
  Provides guidance and compliant implementation patterns for Google Play Developer Program policies.
  Use when selecting Android permissions, designing media selection flows, or choosing foreground services and execution architectures.
---

# Google Play Policy Compliance

Guidelines, prohibited anti-patterns, and compliant code implementations to
ensure Android apps adhere to Google Play Developer Program policies.

## Policy Reference Index

-   **Permissions & APIs**
    ([permissions_and_apis.md](references/permissions_and_apis.md)): Photo
    Picker over storage permissions, location access constraints, and restricted
    permissions.
-   **App Metadata & Branding** ([app_metadata.md](references/app_metadata.md)):
    Title $\le 30$ chars, no emojis/ALL CAPS/buzzwords, and anti-impersonation.
-   **System Integrity**
    ([system_integrity.md](references/system_integrity.md)): Prohibition on
    Dynamic Code Loading (DCL) and explicit `foregroundServiceType`
    declarations.

--------------------------------------------------------------------------------

## Core Development Rules

1.  **Permissions Minimization**: Never request broad permissions when
    zero-permission alternatives (Photo Picker, SAF, standard Intents) exist.
2.  **Clean Metadata**: Keep app titles $\le 30$ characters and free of emojis,
    all-caps, or promotional claims.
3.  **No Dynamic Execution**: Never download and execute external `.dex`,
    `.jar`, or `.so` files at runtime.
