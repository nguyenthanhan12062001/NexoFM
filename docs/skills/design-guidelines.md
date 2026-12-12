---
name: "design-guidelines"
description: >-
  Provides design guidelines for building polished, distinctive Android interfaces with Jetpack Compose.
  Use when building any Android app, screen, component, or user-facing UI. Also use when styling,
  beautifying, or improving the visual design of existing Android code. Helps the agent generate creative,
  production-grade code and Material 3 layouts that avoid generic "AI slop" aesthetics.
---

This skill guides the creation of distinctive, high-fidelity Jetpack Compose
interfaces. Implement real working Kotlin code with exceptional attention to
visual polish, modern typography, and creative layout choices that avoid generic
AI-generated defaults.

## Creative Intent

Before coding, establish a clear, cohesive visual direction:

*   **Select a Theme:** Choose one intentional vibe (e.g., clean minimal,
    premium dark, playful, warm organic) and ensure all typography, shapes, and
    colors strictly align with it.
*   **Avoid generic AI defaults:** Do not use plain gray backgrounds, default
    system fonts, or unstyled card lists.
*   **Restraint & Precision:** Good design comes from precision, not complexity.
    Bold minimalism and striking layout asymmetry outperform cluttered visual
    accents.

## Creative Direction

Avoid generic AI slop (system font defaults, purple-on-white gradients, or gray
cards). Commit to a bold aesthetic (e.g., minimal, brutalist, luxury dark,
playful):

*   **Asymmetry & Depth:** Use overlapping layers (`Box` + `offset`) and
    grid-breaking elements.
*   **Atmosphere:** Use linear/radial gradient brushes or custom Canvas drawings
    (`Modifier.drawBehind`) instead of solid flat colors.

## Android Styling Guidelines

*   **Typography:** Pair distinct display fonts (Google Fonts bundled locally in
    `res/font/` with one `font-util install` call for all families; read the
    `android-typography` skill before running `font-util`) with a clean body
    font. Always use `sp` for accessibility scaling.
*   **Colors & Themes:** Use semantic tokens (`MaterialTheme.colorScheme`) in
    `Theme.kt`. Support dark theme if desired. Prefer dominant colors with sharp
    accents.
*   **Empty States:** Display placeholder icons with a friendly tip for empty
    lists/charts to enhance first-launch UX.
*   **NavigationBar:** Prefer standard M3 navigation bars with consistent active
    pill indicators.
*   **Iconography:** Prefer standard M3 Icons. Choose active/inactive styles
    (filled vs outlined) consistently.
*   **Visual Feedback:** Always provide ripple feedback on clickable components
    (`Modifier.clickable`) to avoid "dead" taps.
*   **Motion:** Prefer spring animations (`spring()`) and staggered reveals
    (`AnimatedVisibility`) for transitions under 300ms.
*   **Surface Depth:** Use M3 `tonalElevation` and semi-transparent layered
    cards to establish visual hierarchy.

## Technical Implementation Rules

*   **Notch & Navigation Bar Safe Areas:**
    *   Always call `enableEdgeToEdge()` to support full-bleed content.
    *   To avoid camera notch clipping at the top, apply
        `WindowInsets.safeDrawing` padding or status bar insets.
    *   To avoid system navigation bar (gesture pill or 3-button nav) overlap at
        the bottom, ensure navigation components (e.g., standard M3
        `NavigationBar`) respect `WindowInsets.navigationBars`.
    *   If implementing a **custom bottom navigation** bar, row, or floating
        bar, you **MUST** explicitly apply
        `.windowInsetsPadding(WindowInsets.navigationBars)` or
        `.navigationBarsPadding()` to avoid cutting off bottom icons, active
        pills, or text labels.
    *   Ensure parent layouts do not prematurely consume bottom/navigation
        insets, preventing child components from automatically adjusting.
*   **Tappable Targets:** Enforce minimum touch target of 48.dp size using
    `minimumInteractiveComponentSize()`.
*   **Compose Dimension Extensions (.dp):** When specifying layout dimensions
    (width, height, spacing, padding, etc.) in Jetpack Compose (Kotlin) code,
    you must use the `.dp` extension (e.g., `8.dp`, `24.dp`, `2.5.dp`).
*   **State & Data:** Use MVVM (`ViewModel` + `MutableStateFlow`) with a
    Repository layer backed by the appropriate persistence engine per the data
    persistence guidelines.
