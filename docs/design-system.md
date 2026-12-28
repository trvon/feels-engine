# Feels Engine design language

Editorial, calm, photos first. A page reads top to bottom like a magazine
spread: an eyebrow, one serif headline that states what is happening, sections
with small-caps eyebrows, generous vertical rhythm, one filled button at most.

## Where it lives

| What | File |
|---|---|
| Tokens: spacing, radii, grid, sizes | `app/src/main/kotlin/dev/fengine/wallpaper/ui/design/Tokens.kt` |
| Components | `app/src/main/kotlin/dev/fengine/wallpaper/ui/design/Components.kt` |
| Theme: Material You colours, serif display type | `app/src/main/kotlin/dev/fengine/wallpaper/ui/Theme.kt` |
| Copy helpers | `app/src/main/kotlin/dev/fengine/wallpaper/ui/Format.kt` |
| Responsive rules (columns, cover width, max content width, page margin by window width) | `app/src/main/kotlin/dev/fengine/wallpaper/ui/design/Layout.kt` |
| Home single-notice selector (75/25 viewport budget) | `app/src/main/kotlin/dev/fengine/wallpaper/ui/HomeNotice.kt` |
| Enforcement | `app/src/test/kotlin/dev/fengine/wallpaper/ui/DesignLanguageTest.kt`, `invariants/LayoutSpecProperties.kt`, `invariants/HomeNoticeProperties.kt` |

## Small phones, tablets, foldables

`LayoutSpec.forWidth(windowWidthDp)` is the only place that reacts to size.
Horizontal page margins scale with window class: `12 dp` under `380 dp`
(sandwich cover screens and small phones), `20 dp` from `380` to `599 dp`
(compact phones, Quiet Paper whitespace), and `24 dp` at `600 dp` and wider
(unfolded foldables and tablets). `Page`, `Sheet` and `railPadding()` all read
`pageMargin` from `LayoutSpec` so every edge stays aligned to one keyline.
Compact widths keep 3 columns and 128 to 150 dp covers; medium (unfolded
foldables, small tablets) goes to 4 columns and 170 dp; expanded (tablets) to
6 columns and 190 dp. Content is capped at 600, 720 or 840 dp and centred so
text lines stay readable on wide screens. Chip rows wrap instead of clipping.
`Page` provides the spec through `LocalLayout`; components read it, screens
never branch on width themselves.

Wallpaper placement is separate from UI layout: `WallpaperCrop.fit` computes an
explicit crop per target display (phone, tablet, cover and inner panels on a
foldable) and `Displays` supplies the sizes, so the system never guesses.

## Rules

- Screens compose `Page`, `Section`, `Headline`, `Eyebrow`, `Caption`,
  `BodyMuted`, `ActionGroup`, `ChipRow`, `ChoiceControl`, `Segmented`,
  `StatusCard`, `PhotoGrid`, `PhotoTile`, `CoverCard`, `NewCoverCard`,
  `ActionBar`, `TextAction`, `SwitchRow`, `ChoiceRow`. Material 3 controls
  appear inside those components, or as the page's single `Button`, tonal
  buttons, switches and text fields.
- No raw dp in screens. Every dimension is a token from `Space`, `Radius`,
  `Grid` or `Size`. No `OutlinedButton` anywhere in `ui/` (use
  `FilledTonalButton` or `TextAction`), and no direct `ModalBottomSheet(` or
  `Dialog(` outside `ui/design/Components.kt`. `DesignLanguageTest` fails the
  build otherwise.
- 75/25 content-first viewport budget: on Home, `HomeNotice.pick` renders at
  most one highest-priority notice (`Health` > `MotionLost` > `OrphanPhotos` >
  `MotionOffer`) inside a compact `StatusCard` so the `Groups` photo rail stays
  above the fold on compact phones and sandwich covers.
- Progressive disclosure (Layer 0 calm default, Layer 1 technical depth on
  request): technical hooks such as the offline weather broadcast intent
  (`dev.fengine.wallpaper.UPDATE_WEATHER`) stay hidden until the user enables
  local weather broadcasts in Settings, and the bulk Google Photos Share guide
  on `GroupScreen` starts collapsed once a group already has photos.
- Compact segmented rule: `ChoiceControl` uses `Segmented` for 2–3 options on
  `Lane.COMPACT` (and up to 5 on `Lane.WIDE`), and falls back to a wrapping
  `ChipRow` when a picker has more than 3 options on `Lane.COMPACT` so labels
  never wrap or clip at large text scales.
- Thumbnails: `PhotoImage` backs thumbnail loads with a bounded in-memory LRU
  cache (16 MB) so scrolling and Home <-> Group navigation avoid redundant
  decodes.
- One headline per page, serif (`displaySmall`). Eyebrows are `labelLarge`
  upper case in the secondary colour. Body copy in muted `bodyLarge`/`bodySmall`.
- Photos: square tiles in explicit rows of `LayoutSpec.columns` (3 on phones),
  8 dp gap, 12 dp radius; the last row is padded so every tile is the same
  width. Never a flow layout: it breaks rows on a thumbnail's intrinsic width.
  Covers: portrait 0.8, 20 dp radius, 150 dp wide in a horizontal rail. Badges
  are white on a scrim so they read on any photo. Remove is a 26 dp disc inside
  a 44 dp tap target in the top-right.
- There is one kind of group. Its page shows photos before machinery: name,
  screens, one photo grid (added and found photos together, found ones
  badged), then "Also find" with the optional description, and the on-device
  AI card last, only once a description has text.
- One photo, one tile: the picker and the library name the same file with
  different URIs; `PhotoId.identity` unifies them (`data/PhotoId.kt`).
- Home keeps groups, screen assignments, rotation pause/resume and photo actions.
  Settings is secondary navigation from the header or Schedule action. Its
  Rotation, Wallpaper, Screen saver and Appearance sections use tonal containers.
  Radio rows explain exclusive choices; switches represent booleans. Complete
  time edits save explicitly. Appearance follows the phone, with system colors
  on Android 12+ and a light/dark fallback on older versions.
- One filled button per page (Home: "Start", then "Next photo"). On
  `Lane.COMPACT` it spans the content width; on `Lane.WIDE` it uses a bounded
  minimum width (`Size.primaryButtonMinWidth`) instead of stretching across the
  unfolded screen. Secondary actions are tonal buttons inside a section header
  or text actions grouped with `ActionGroup`. Destructive actions are text.
- Two UX lanes (`LayoutSpec.lane`). COMPACT (under 600 dp: phones, cover
  screens) puts a transient choice in a bottom sheet, under the thumb. WIDE
  (unfolded foldables, tablets) puts the same choice in a centred card at most
  440 dp wide, because a full-width sheet stretches across the hinge and sits
  far from either hand. `Sheet` in `ui/design/Components.kt` picks the lane;
  screens never call `ModalBottomSheet` or `Dialog` directly. Both lanes scroll
  when choices or large text exceed the available height.
- Each choice has one home. Which group a screen shows is chosen only under
  Home > Screens; a group screen says where it shows in one line and holds its
  photos. Choices that change the wallpaper are explicit and immediate. A
  photo's sheet offers "Show now" (that photo, now, rotation continues from it)
  and "Make the cover". Settings > Wallpaper (Still, Motion) reflects what the
  system reports, refreshed on return from Android's chooser, not a stored
  preference: Motion opens the system chooser, Still
  writes the current photos as still wallpapers, which replaces the engine.
- Status and guidance are `StatusCard`s: title, body, and up to two text
  actions inside an `ActionGroup`. Tone: error container for health issues,
  primary container when ready, secondary container when something is in
  progress or needs recovery, surface variant otherwise.
- Copy: sentences, not labels. Say what the app is doing ("Every hour, from
  Family."). Never ids, file names or raw error strings in the UI.
- Accessibility: tap targets at least 48 dp including padding, every image has
  a content description or is explicitly decorative, system text scaling is
  never suppressed, colours come from the Material scheme so dark mode and
  dynamic colour just work.
