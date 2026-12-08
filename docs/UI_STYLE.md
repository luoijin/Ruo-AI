# UI Style: Ruo AI (monochrome, drawer-based chat)

- **Purpose:** Authoritative design system and layout for the Ruo AI Android UI: tokens, components, shell (top bar, drawer, composer), chat and settings screens.
- **Audience:** Android engineers and agents.
- **Status:** Draft
- **Last updated:** 2026-12-07
- **Related docs:** [ANDROID_CLIENT](ANDROID_CLIENT.md), [PRODUCT](PRODUCT.md), [AI_PIPELINE](AI_PIPELINE.md), [SECURITY_PRIVACY](SECURITY_PRIVACY.md)

This file **supersedes the "Visual direction" section of [ANDROID_CLIENT](ANDROID_CLIENT.md)** (the teal/amber palette and the Inter/JetBrains Mono choice). Update that section to link here.

## 1. Scope and ground rules [v1]
- Build every screen in this style. Business logic, data flow, API calls, persistence and the Rust bridge are not changed by styling work.
- **Strictly monochrome** inspired by a calm "stoic" look: light gray canvas, white rounded surfaces, near-black pill buttons, lowercase titles ending in a period, small letter-spaced uppercase labels, grouped list rows, full-black dark mode. Use these as STYLE inspiration only: no third-party brand names, logos, wording or icons. Use Ruo AI's own name, strings and features.
- **No bottom navigation bar anywhere.** Navigation is a top bar, a left drawer and pushed screens.
- Jetpack Compose only (the stack on main). All styling comes from tokens defined once in `:core:ui` (a `RuoTheme` with colors, type, shapes, spacing exposed through CompositionLocals; map to Material3 roles only where a component needs it). No raw hex, `Color(0x...)` or magic numbers in screens or components.
- No new dependencies without reporting name, version, licence and official source URL. Prefer vector drawables over icon libraries.
- Screen titles live in `strings.xml` as lowercase with a trailing period ("history.", "settings."), not transformed in code, so they localize. Filipino strings go in `values-fil/` and are listed in `docs/FILIPINO_REVIEW.md` for the owner.

## 2. Palette (no hues)
Hierarchy comes from lightness, weight, size and spacing. The only color is a muted error red for destructive actions and validation errors. Status (selected, disabled, success, warning) uses icon + label + weight or fill, never a hue.

| Token | Light | Dark |
|---|---|---|
| canvas (screen background) | `#F3F3F3` | `#000000` |
| surface (cards, composer, drawer, sheets, dialogs) | `#FFFFFF` | `#121212` |
| surfaceMuted (chips, inputs, selected rows) | `#F1F1F1` | `#1C1C1C` |
| ink (primary text, primary buttons) | `#111111` | `#F5F5F5` |
| onInk (text/icon on primary buttons) | `#FFFFFF` | `#000000` |
| inkSoft (secondary text) | `#5E5E5E` | `#A6A6A6` |
| inkFaint (disabled/decorative only) | `#8A8A8A` | `#6B6B6B` |
| hairline (dividers, thin borders) | `#E6E6E6` | `#262626` |
| scrim | `#000000` at 32% | `#000000` at 60% |
| error (destructive/validation only) | `#B3261E` | `#F2B8B5` |

Rules: light mode surfaces have no border and a very soft shadow (about y 2-4dp, blur 12-16dp, black 6-8%). Dark mode uses no shadow and a 1dp `hairline` border. The primary button inverts in dark mode. Essential text must reach 4.5:1 contrast in both themes; use `inkSoft` (never `inkFaint`) for text users must read. Flat canvas, no colored glows. Theme options: Automatic (default), Light, Dark. (A "Graphite" dark variant is out of scope.)

## 3. Typography
Bundle **Plus Jakarta Sans** static Regular, Medium, SemiBold and Bold as `res/font/plus_jakarta_sans_{regular,medium,semibold,bold}.ttf` in `android/core/ui/src/main/res/font/`, with each weight declared explicitly in the `FontFamily`. Code uses a monospace (system monospace unless a bundled mono font is approved). Keep the font's licence text in the repo (see section 11).

| Style | Size / line | Weight | Tracking | Use |
|---|---|---|---|---|
| screenTitle | 28sp / 36 | Bold | -0.2 | lowercase screen titles, drawer app name |
| heroTitle | 32sp / 40 | Bold | -0.25 | empty-chat greeting |
| sectionTitle | 22sp / 28 | SemiBold | 0 | card titles |
| rowTitle | 16sp / 24 | SemiBold | 0.1 | list and drawer rows |
| bodyLarge | 16sp / 24 | Regular | 0.1 | chat text |
| body | 14sp / 20 | Regular | 0.1 | secondary text |
| caption | 13sp / 18 | Regular | 0.2 | timestamps, metadata |
| button | 14sp / 20 | SemiBold | 0.1 | buttons |
| chip | 12sp / 16 | Medium | 0.3 | chips, badges |
| overline | 11sp / 16 | SemiBold | 1.6 | UPPERCASE section labels in `inkSoft` |

All text in `sp`. Layouts survive font scale 1.3x and 2.0x (no fixed text heights, wrapping allowed, no clipping).

## 4. Shape, spacing, elevation
Radii: card 24dp; drawer right corners 32dp; composer 28dp (pill for one line, rounded rectangle when multi-line); bottom sheet top corners 28dp; dialog 28dp; menus 16-20dp; buttons, chips, search and segmented controls fully pill-shaped. Spacing: screen padding 16-20dp, card padding 20dp, gap 12dp, section gap 24dp, minimum touch target 48dp. One idea per card, generous whitespace.

## 5. App shell [v1]
### 5a. Edge-to-edge
Transparent status and navigation bars, icon style per theme, correct insets (status bar, gesture area, cutout, IME).
### 5b. Top bar (chat screen, pinned)
On the canvas color, never scrolls. **Left:** 44-48dp round `surface` button with a two-line "menu" glyph (second line shorter) that opens the drawer. **Center:** the conversation title (one line, ellipsized) once a conversation exists. No new-chat button on the top bar; New Chat remains in the drawer. Buttons get the soft shadow (light) or hairline (dark). Optional study-mode pill, see section 7. 24dp line icons.
### 5c. Drawer (left, slide-in)
Opens from the menu button and by edge swipe; closes by scrim tap, swipe left, or back (enable predictive back on Android 14+; Material3 `ModalNavigationDrawer`, verify it is already available on main). Width about 80% (max 360dp), `surface`, 32dp right corners, scrim behind, about 280ms decelerate.
- **Header:** app name "ruo." in `screenTitle`, left-aligned; a round search button on the right (pushes the search screen).
- No separate Settings destination; the pinned account/avatar opens Settings.
- Inset `hairline` divider, then the **conversation list**: plain text rows (one line, ellipsis, min height 48dp), the active one on a `surfaceMuted` pill, optional `overline` date groups (TODAY, PREVIOUS 7 DAYS). Long-press opens a menu: rename, delete (delete confirmation in the error color). Show the 9 most recent by default, end with a "see all" row in `inkSoft` that expands the list in place (the drawer scrolls); no separate history screen.
- **Pinned bottom:** "new chat" primary pill (`ink` fill, `onInk` text, leading icon, min height 48dp) on the left and a round avatar on the right (initials in `ink` on `surfaceMuted`, thin `surface` ring; opens settings). A gradient fade (surface at 0% alpha to solid `surface`) sits behind it so the list fades under it.
### 5d. Pushed screens
Search, settings and sub-screens push in with a fixed header: round back button, then a large left-aligned lowercase title (search instead pairs the back button with a pill search field on the first row). No bottom bar.
### 5e. Composer (bottom of chat)
Floating monochrome `surface` card above the navigation or keyboard insets, 12-16dp side margins, anchored to the bottom edge (never vertically centered). It rises with the keyboard and sits immediately above it. The two-row layout keeps the text field (`bodyLarge`, placeholder in `inkSoft`) above the attachment and action controls; `+` opens Camera, Photos, and Files, while Mic and Send/Stop remain inline on the right. Send uses an arrow-up; Stop appears while streaming. Disabled controls use `surfaceMuted` fill and `inkFaint` icons. A bottom-to-top canvas scrim fades the last part of the message list into the composer, with a transparent canvas at its top and solid canvas at the bottom; it must not intercept touches. The message list has bottom padding so the last message clears it.

## 6. Chat screen [v1]
- **Empty state:** centered in the free area: a small monochrome Ruo mark and a lowercase greeting in `heroTitle` from `strings.xml` (for example "how can i help."). No suggestion pills unless the app has them.
- **Messages:** user messages right-aligned `ink` bubbles with `onInk` text, 20dp radius (6dp on the tail corner), max width about 80%. Assistant messages left-aligned as plain text on the canvas (long answers) or a `surface` card (24dp); never colored. Selectable text. Copy and regenerate actions align to the reply's left edge with compact spacing. Timestamps in `caption`/`inkSoft` only if already shown.
- **Waiting and streaming:** after send, show "waiting for the model" (`inkSoft` `body` text plus three small `inkSoft` dots with a gentle sequential fade; first-token delay has been 4 to 29 s, so this state matters). Then the response grows in place with no layout jumps. Batch incoming deltas (for example flush at most every 30-60 ms) and use stable item keys, so the list does not recompose per token.
- **Message actions** under assistant messages (copy, regenerate, feedback if they exist): small round icon buttons (`inkSoft`, 40dp touch targets). Long-press on any message opens a dropdown (`surface`, 20dp radius, soft shadow).
- **Scroll-to-bottom:** 40dp round `surface` button with a down arrow when scrolled up.
- **Markdown/code:** headings follow the type scale; inline code in a `surfaceMuted` pill with monospace; code blocks on `surfaceMuted` (light) or `#1C1C1C` (dark), 16dp radius, copy button at top right, horizontal scroll; blockquotes with a 3dp `hairline` left rule; links in `ink`, underlined; tables with hairline dividers. Choose the Markdown renderer after checking licence, size and maintenance (report it).
- **Errors and offline:** inline and calm in the assistant message area: `body` text and an optional "retry" secondary pill; quota and rate-limit errors show the retry time; no red except destructive actions. A persistent offline banner (`surfaceMuted` pill under the top bar with an offline icon and text) while disconnected.

## 7. NLP-specific UI [v1]
All monochrome, never color-coded.
- **Language chip:** a small chip (`chip` style, `surfaceMuted`, hairline) with the detected language of the latest user message (for example "taglish", "cebuano", "english") shown under the top bar or in an assistant message's metadata row. Tapping it opens a bottom sheet with a response-language override (auto, English, Filipino, Cebuano).
- **Study mode:** a pill in the top bar (icon + "study"); off = `surface` with hairline, on = `ink` fill with `onInk` text. When on, assistant messages show a step indicator chip: "hint 1 of 3" with three small dots (filled for steps reached), no hue. A "show full solution" secondary pill appears on steps 1-2.
- **Privacy notice:** the free Gemini tier uses submitted content to improve Google's products (see [SECURITY_PRIVACY](SECURITY_PRIVACY.md)). Show a one-time bottom sheet before the first message; keep the full policy under About > Privacy Policy. It must say this plainly.

## 8. Sign-in screens [v1]
Pushed-style screens on the canvas: lowercase title ("sign in."), one `surface` card with a pill email field and a primary "send code" pill; then a code screen with a pill field and a primary "verify" pill; errors inline in `body` text (error color only for validation errors). No bottom bar, no social-brand buttons. Google sign-in is added only when the OAuth clients exist, as a secondary pill with the app's own wording.

## 9. Settings [v1]
Pushed screen from the avatar: lowercase "settings" title, groups with `overline` labels, GroupedList cards with chevron rows: **theme** (pushed sub-screen with System, Light, Dark, no selection circles or Light/Dark icons), **response language**, **study mode default** (toggle), **ui language** (English, Filipino, no selection circles), **about** (Terms of use, Privacy policy, Open source licenses, version, and attributions), **sign out** (destructive confirmation in the error color; signing out wipes local data, see [RUST_CORE](RUST_CORE.md)). Persist the theme choice and apply it before the first draw (no flash of the wrong theme); update system-bar icon style on change.

## 10. Components (build once, reuse)
RoundIconButton (40 visual / 48 touch) · PrimaryButton and SecondaryButton (pill, min 48; primary `ink`/`onInk`, secondary `surface` with hairline; pressed scale 0.98; disabled `surfaceMuted`/`inkFaint`) · Card · SectionHeader · Chip (selected = `ink` fill) · SegmentedPillTabs (only if needed) · GroupedList and ListRow (rows inside one card, inset hairlines, min 56dp, label left, value and chevron right) · CheckRow (optional filled `ink` circle with check when selected) · Toggle (pill track off `hairline`, on `ink`, white knob) · SearchField (pill, `surfaceMuted`) · BottomSheet (28dp top radius, drag handle, scrim) · Dialog and menu · Snackbar (`ink` pill, `onInk` text, above the composer) · Empty/error state · Typing dots. No skeletons for local UI.

## 11. Icons and assets [v1]
- **Fonts:** `android/core/ui/src/main/res/font/plus_jakarta_sans_*.ttf` (names lowercase, digits, underscores only). Keep the font's licence text (believed SIL Open Font License 1.1; confirm from the file you downloaded) at `docs/third-party/plus-jakarta-sans-OFL.txt`.
- **Icons:** the Solar icon set, **linear/outline style only**, converted to Android vector drawables in `android/core/ui/src/main/res/drawable/` named `ic_<name>.xml`, tinted with the current content color (16dp inline, 20dp buttons, 24dp top bar and drawer). Convert only the icons used (about 25): menu, new chat, search, settings, send (arrow up), stop, copy, regenerate, thumbs up, thumbs down, more, back, chevron right, chevron down, check, close, delete, rename (pen), sun/moon (theme), language, study (book or lightbulb), offline, alert, share. Do not commit the whole set. The Solar set is believed to be CC BY 4.0 (attribution required); UNVERIFIED: read the licence file shipped with the download. Record the attribution in `docs/third-party/solar-icons-LICENSE.txt` and in the app's "about" screen. No emoji as UI icons.

## 12. Motion
Fast and subtle, shared duration constants. Drawer 280ms decelerate; sheets and dialogs about 250ms ease-out; toggles and chips 150ms; press feedback scale 0.98 over 80ms. Pushed screens slide in from the right (about 25-30% of the width) plus fade, about 280ms (pop about 240ms); fixed header and composer do not slide with content. Messages appear with a 150ms fade; historical messages do not animate. Respect the system reduce-motion setting (short fades instead of slides and scales).

## 13. Accessibility
4.5:1 contrast for essential text and 3:1 for meaningful icons and borders in both themes; touch targets at least 48dp; a content description on every icon-only control (from string resources); TalkBack order top bar, content, composer; the drawer announces open and close; a polite live announcement when a reply finishes; nothing relies on color alone; no text below 11sp (overline) or 12sp otherwise.

## 14. Verification [v1]
1. Build and lint with the exact commands used (Gradle wrapper, Android Studio JDK); zero errors, no new lint errors; existing tests pass.
2. Grep: no raw hex or `Color(0x...)` outside theme files, no non-gray color except the error token, no `NavigationBar`/`BottomNavigation`, no hard-coded font sizes outside the theme, no hard-coded user-facing strings.
3. On the phone, screenshots in light and dark of: empty chat, a conversation with a long answer containing a code block and a list, the waiting state, streaming, the drawer open with several conversations, history, settings and the theme sub-screen, a bottom sheet, the sign-in screens and an error state. Also check keyboard open with a multi-line composer, font scale 1.3x and 2.0x, gesture and 3-button navigation, and back closing the drawer. Store screenshots under `docs/screenshots/`.
4. Report the contrast of the main text/background pairs and anything not verified.

## 15. Out of scope for v1
Bottom navigation, accent colors, Graphite theme, pull-to-refresh, skeleton screens, attachment "+" and mic buttons, suggestion pills, plan/upgrade pill (billing is v2).