# Interface guidance

Build project screens with `MahjongUi`, `MahjongButton`, `MahjongSlider` and
`MahjongEditBox` so they share the same appearance and native input behavior.
Use their existing palette and drawing helpers rather than introducing a
separate visual style for each screen.

## Appearance and controls

The interface takes its materials from the table itself. Depth comes from these
materials and from tile thickness, not from staggered or slanted layouts:

- **Panels.** A screen's content sits on felt inside a wooden frame
  (`MahjongUi.panel`). Keep text and controls `MahjongUi.INSET` inside the
  panel's outer edge on every side, so nothing touches the frame; where the
  window allows, make room for this margin by widening the panel instead of
  narrowing its content. Small overlays over the table, such as the dice or
  hint pop-ups, are grooves. Fill the window with the panel and let rows and
  buttons grow into the space, instead of leaving empty felt around small
  controls. Lay out for the default GUI scale of a 1080p screen (480 x 270) as
  well as the small viewport described below.
- **Grooves.** A group of related content, such as a roster row, a list or a
  grid of values, sits in a groove cut into the felt (`groove`). The viewer's
  own row is a lacquer-red groove (`ownGroove`). A list that can grow takes the
  space available and scrolls; never size its background to the entries it has
  today.
- **Plaques.** A player in the standings or the point changes stands on a black
  lacquer plaque with a brass rim (`plaque`); the viewer's own plaque is
  lacquer red.
- **Tiles.** Buttons are tiles lying on the felt, with an ivory face over a
  visible body (`MahjongButton`, `MahjongUi.tile`). Only the one primary action
  of a screen is brass. Destructive actions, such as leaving or dissolving a
  room, are solid lacquer red. In a group of choices, such as variants or
  result pages, the chosen one is turned face up and lifted and the others lie
  face down (`selected`); independent on and off switches are face up when on.
  Rows of a list that lead elsewhere are option rows, not tiles.
- **Dropdowns.** Choose one value from a list with a dropdown: the button or
  option row shows the current value and a triangle (`dropdown`), and its list
  opens beside it with the current value checked (`MahjongDropdown`). Never open
  a separate screen to pick one value, and use a dropdown instead of a row of
  tiles when the choices may not fit in one row, such as variants or
  leaderboard categories.
- **Check items.** Several independent on and off switches that apply to one
  subject, such as the conditions of a winning hand, are check items: a
  checkbox followed by its label, sized to the label and packed left to right
  in a fixed order (`MahjongButton.check`, `CheckFlow`). A group of seven or
  more items is aligned to equal columns that share the width, as many as
  leave each column wide enough for at least three quarters of the items. A
  longer item spans two or more columns, so every item starts at a column edge
  and one long label does not widen the whole group. An item with an
  explanation carries a small `?` help button after its label. A switch that
  does not apply stays in its place and is disabled, so the layout never moves
  when a value changes.
- **Text.** Text stands on its own: never give a single word or number its own
  box, fill or chip. Large text is the vanilla font scaled by whole numbers with
  the vanilla drop shadow (`big`), never outlined. Distinguish statuses and
  names inside a sentence by color. Gains and losses use the positive and
  negative colors, and point differences from the viewer use the lead blue color
  for a lead and the negative color for a deficit; ranks use the rank colors;
  brass marks first place, focus and names set apart inside text.
- **Receipts and seals.** Scoring rows of a win sit on an ivory receipt with ink
  text. A hand grade is a red seal stamped beside the points.
- **Portraits.** A portrait fills its square and has no frame: players show
  their skin's face, companions the head of their current model and computer
  players a drawn face.
- **Motion.** Entrances slide and fade for at most 250 ms per element, and lists
  stagger by about 70 ms (`UiMotion`). Store start times on the screen, because
  widgets are rebuilt. Content must reach its final state immediately when
  animations are turned off in the personal settings.

Surfaces are textures tiled at one texel per interface pixel: the felt, paper,
and the bone, jade, brass, lacquer and stone of tiles and plaques. Frames,
grooves, plaque rims and the seal are nine-slice sprites drawn over them. Change
these textures with the texture script described in the
[development guide](DEVELOPMENT.md#source-organization) instead of drawing
patterns in code. Selected, focused and disabled controls must be
distinguishable without relying on color alone.

The shared widgets retain Minecraft's keyboard navigation, narration, text
editing, drag handling and sounds. Preserve these behaviors when changing a
control's appearance, including when a screen rebuilds after a state update.

Write labels using [TERMS.md](../TERMS.md), including its full-name requirements
and language-specific abbreviations, and follow vanilla wording: a container
screen is titled with its block's name. Do not add instructions to the
interface, such as a line explaining what to click; a control's label and its
tooltip carry its meaning. Do not join parts of a label with separator marks
such as a middle dot. Size controls to fit their labels or wrap the text
instead of removing essential nouns. When visual truncation is unavoidable,
keep the complete label in the tooltip and narration; a label that is fully
visible is not repeated as a tooltip. A tooltip may briefly explain a control's
effect or why it is unavailable; it should not list conditions, defaults or
consequences the player does not need at that moment, nor contain a mahjong
tutorial. Keep messages equally short.

## Screen organization

Keep room membership, match rules and personal preferences in separate groups.
The lobby selects the mahjong variant; the rule editor sets the player count
and preset for that variant. Present the player count as one mutually exclusive
choice, not as separate settings for three-player and four-player play. Show
category navigation when the editor first opens and keep it visible while
visiting its preset, award and help pages.

These child pages return to the same rule draft, including unfinished numeric
input. Category changes and resizing must preserve that input as well. Show an
applied change only after server acknowledgement. If the server rejects a draft,
retain it for correction; Reload explicitly replaces it with the confirmed room
settings. Explain permission restrictions where the affected controls appear.

Ordinary screens fit a 320 x 240 logical viewport by wrapping or paginating
content. The immersive table instead preserves a single 1280 x 800 layout,
scaled uniformly and centered with black bars around unused space. Transform
pointer coordinates back into that same canvas so resizing does not separate
click targets from the visible controls and tiles. Lay out controls, seats and
settlements on that canvas in units of `TableCanvas.interfaceScale`, exactly one
GUI pixel each, so they keep the size they have in the seated view at every
window size, and keep them clear of the hands and of the table corners where
melds collect.

## Mahjong table and result screens

Keep the mahjong table within its compact 3 x 3 block footprint. Fit hands and
melds using the space actually occupied by tiles rather than enlarging the
furniture or reserving empty meld slots. Preserve each variant's physical
arrangement and use the same geometry for rendering, animation and picking,
so a moving tile's click target follows its visible position. When a tile's
identity is hidden from the viewer, its face must remain covered through glass
bodies and from every camera angle.

Keep action buttons, clocks and hints clear of the player's hand and public
tiles. In result screens, reserve the final layout before revealing scoring
rows so the content does not jump. Riichi mahjong results present the points
before the hand grade. Winner selection, point changes and final standings
must remain accessible at small window sizes, including during the readout.
