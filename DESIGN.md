---
version: alpha
name: Wishdrift Cobalt
description: "An airy, gift-first iOS style: a white-to-periwinkle sky gradient, product cut-outs that float without containers, a small white plus badge pinned to every wishable object, a white name capsule with stacked avatars, heavy near-black grotesque headlines, and one saturated cobalt capsule as the only loud element on screen."
colors:
  primary: "#0B5BE4"
  accent: "#F0705A"
  light:
    sky-top: "#FFFFFF"
    sky-mid: "#F3F6FE"
    sky-bottom: "#DDE5FB"
    surface: "#FFFFFF"
    cobalt: "#0B5BE4"
    cobalt-deep: "#0846B8"
    cobalt-soft: "#E4ECFD"
    ink: "#0D1017"
    text: "#2A2F3A"
    secondary: "#5F6675"
    tertiary: "#9AA1B2"
    hairline: "#C9D0E0"
    outline: "#8E96A8"
    mint: "#1FA971"
    mint-soft: "#DDF4E9"
    coral: "#F0705A"
    coral-soft: "#FDE7E2"
    tile-oat: "#F4EFE6"
    tile-sage: "#E7EEE3"
    tile-mist: "#E8EDF9"
    tile-blush: "#F8EAE6"
    tile-butter: "#F8F1DA"
typography:
  display: { fontFamily: SF Pro, fontSize: 34px, fontWeight: 700, lineHeight: 1.08, letterSpacing: -1.0px }
  figure: { fontFamily: SF Pro, fontSize: 46px, fontWeight: 700, lineHeight: 1.0, letterSpacing: -1.6px }
  lede: { fontFamily: SF Pro, fontSize: 17px, fontWeight: 400, lineHeight: 1.35 }
  pill: { fontFamily: SF Pro, fontSize: 17px, fontWeight: 600, lineHeight: 1.0 }
  row-title: { fontFamily: SF Pro, fontSize: 15px, fontWeight: 600, lineHeight: 1.25, letterSpacing: -0.2px }
  body: { fontFamily: SF Pro, fontSize: 15px, fontWeight: 400, lineHeight: 1.4 }
  meta: { fontFamily: SF Pro, fontSize: 13px, fontWeight: 400, lineHeight: 1.3 }
  tag: { fontFamily: SF Pro, fontSize: 12px, fontWeight: 600, lineHeight: 1.0 }
rounded:
  tile: 18px
  card: 26px
  hero-card: 30px
  logo: 8px
  bar: 10px
  pill: 9999px
  badge: 9999px
spacing:
  margin: 20px
  card-padding: 18px
  card-gap: 14px
  grid-gap: 12px
  pill-height: 56px
  chip-height: 36px
  badge-size: 28px
  tab-height: 64px
---

# Design System: Wishdrift Cobalt (iOS)

All dimensions are iOS points (front matter writes `px`; 1px = 1pt). Reference device: iPhone 17 Pro, 402pt wide.

## 1. Visual Theme & Atmosphere

Wishdrift Cobalt looks like a shop window photographed on an overcast morning: nothing but soft daylight and a few desirable objects hanging in it. The canvas is a vertical **sky gradient** — pure white at the top, drifting to a pale periwinkle (`#DDE5FB`) at the bottom, with a faint white radial bloom behind the hero object. There is no texture, no pattern, no divider.

The signature move is **the drift**: product cut-outs (a candle, a kettle, a plaid throw) sit directly on the sky with no card, no frame and only a blurred contact shadow, each tilted a few degrees and spaced like a loose constellation. Every object carries a **28pt white plus badge** on its edge — the product's promise that anything, from any store, can be added with one tap. In the middle of the drift a **white name capsule** with overlapping avatars names whose list this is.

Type is one family: heavy, tightly tracked near-black headlines over relaxed cool-grey explanation. **Cobalt** (`#0B5BE4`) is the only saturated hue and belongs to action; pastel tiles appear only behind small product art in grids.

**Key Characteristics:**
- Sky gradient `#FFFFFF → #F3F6FE → #DDE5FB`, top to bottom, on every screen
- Container-less floating product art with a blurred contact shadow, tilted −6° to +7°
- White circular plus badge (28pt, cobalt bold `plus`, shadow `#1B2A55 16% / r6 / y3`) attached to each object
- White name capsule: stacked 36pt avatars + 16pt semibold label, shadow `14% / r16 / y8`
- One cobalt capsule per screen (56pt tall, soft cobalt glow) paired with a white outlined capsule
- White cards at 26pt continuous radius with shadow only — no hairline borders
- Floating white tab capsule; the selected tab expands into a cobalt-soft pill with its label

## 2. Color Palette & Roles

### Action
- **Cobalt** `#0B5BE4`: primary capsule fill (subtle top highlight `#1466F0`), plus glyphs, wordmark, progress fills, selected tab, the peak bar of a chart.
- **Cobalt Soft** `#E4ECFD`: progress tracks, "Open" tags, link glyph well, selected tab pill, resting chart bars.

### Ink
- **Ink** `#0D1017`: headlines, prices, card titles, the selected filter chip fill.
- **Secondary** `#5F6675`: ledes, store names, captions.
- **Tertiary** `#9AA1B2`: axis labels, idle tab glyphs.

### Surfaces
- **Sky** gradient — the only background. Never a flat fill.
- **Surface** `#FFFFFF` — cards, badges, capsules, tab bar.
- **Outline** `#8E96A8` (1pt) — the secondary capsule; **Hairline** `#C9D0E0` — idle filter chips and page dots.

### Status & content colour
- **Mint** `#1FA971` on `#DDF4E9`: a gift someone has reserved (check badge, "Priya has it" tag).
- **Coral** `#F0705A` on `#FDE7E2`: the single "Most wanted" heart tag. One per screen.

Contrast: Ink on sky-bottom 15.6:1; white on Cobalt 5.6:1; Secondary on white 5.9:1. Tertiary is never used for interactive labels.

## 3. Typography & Hierarchy

| Role | Font | Size | Weight | Tracking | Use |
|---|---|---|---|---|---|
| Display | SF Pro | 34pt | 700 | −1.0 | Screen titles ("Our new place") |
| Cover Headline | SF Pro | 32pt | 700 | −0.9 | Two centred lines on the cover |
| Figure | SF Pro | 46pt | 700 | −1.6 | Hero money figure, monospaced digits |
| Item Title | SF Pro | 30pt | 700 | −0.9 | Gift name on detail |
| Lede | SF Pro | 17pt | 400 | 0 | Cover subtitle, Secondary, centred |
| Pill | SF Pro | 17pt | 600 | 0 | Capsule button labels |
| Row Title | SF Pro | 15pt | 600 | −0.2 | Gift names in grid, room names |
| Meta | SF Pro | 13–14pt | 400/500 | 0 | Stores, dates, counts |
| Tag | SF Pro | 12pt | 600 | 0 | Status capsules, bar values |

Principles: sentence case everywhere, no all-caps eyebrows. Headlines break by hand into two balanced lines. Every number that can change uses `.monospacedDigit()`. Weight carries hierarchy; colour does not.

## 4. Component & Surface Craft

- **Floating object**: Canvas-drawn cut-out in a 100-unit design space, 92–136pt on the cover (hero 200pt). Contact shadow is a blurred ellipse `#1B2A55 16%`, never a drop shadow on the whole object.
- **Plus badge**: white circle, 28pt (22pt on small art, 34pt on the detail hero). Glyph is 46% of the diameter, bold. Variants swap only glyph and tint: `checkmark` mint = reserved, `person.2.fill` cobalt = group gift.
- **Name capsule**: white, padding 7pt leading / 18pt trailing / 7pt vertical, avatars overlap by 28% with a 2pt white ring.
- **Primary capsule**: 56pt, cobalt, white 17pt semibold, glow `cobalt 28% / r14 / y8`. **Secondary capsule**: white, 1pt outline, Ink label, no shadow.
- **Gift card**: white, 26pt radius, 8pt inner padding; pastel tile 132pt tall at 18pt radius with 112pt art; badge inset 8pt top-trailing; name, store, then price left and status right.
- **Filter chips**: 36pt capsules; selected is Ink with white label, idle is white with hairline. Count sits beside the label at reduced opacity.
- **Tab capsule**: floating, 44pt side margins, 8pt inner padding, 48pt items; shadow `14% / r22 / y10`.

## 5. Layout, Spacing & Rhythm

- Screen margin 20pt; cards 14pt apart; grid gutters 12pt; card padding 18–20pt.
- Cover: wordmark row, then the drift takes all flexible height, then headline, lede, page dots, and the capsule pair 12pt apart, pinned to the bottom.
- Detail: 240pt hero zone with two small satellite objects, then left-aligned title block and cards; the action pair sits on a sky fade so content dissolves beneath it.
- Bottom content inset ≥ 120pt under the tab capsule.

## 6. Data, Media & Interactive States

- **Progress bar**: capsule track in cobalt-soft, cobalt fill; 6pt in rows and cards, 10pt with a light-to-cobalt gradient for the group-gift total.
- **Ring**: 10pt white stroke over 20% white track on the hero card, round cap, starts at 12 o'clock, bold count centred.
- **Bars**: 10pt-radius columns in cobalt-soft; the latest week in mid-blue `#9DBBF6`; the best week in solid cobalt with its value in cobalt. Values sit above bars, dates below in Tertiary.
- **Gift states**: Open (plus badge, cobalt-soft tag), Reserved (mint check badge, "Name has it"), Group (people badge, mini bar + percent).
- **Pressed**: capsules scale to 0.97; badges pop to 1.12 then settle. **Selected**: Ink or cobalt-soft fill, never an outline change alone.

## 7. Do's & Don'ts

**Do**
- Let objects float: no boxes, borders or card behind product art on the cover and detail hero.
- Attach a white plus badge to anything that can be added, always overlapping the object's edge.
- Keep one cobalt capsule per screen and pair it with the white outlined one.
- Use mint only for "someone has this" and coral only for one "Most wanted" tag.

**Don't**
- Don't flatten the sky to a single colour or add a second gradient hue.
- Don't put hairline borders on cards; elevation comes from the soft blue-black shadow.
- Don't use cobalt for body text or decorative fills; it means "act" or "progress".
- Don't use system `List`, grouped `Form` or a large navigation bar.
