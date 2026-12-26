# Terminology and localization

Use this guide when writing or reviewing MChjong's localized text. Interface translations are in `common/src/main/resources/assets/mchjong/lang/`; custom award names and descriptions also appear in `engine/src/main/resources/yaku_sets/`. Choose wording for the language, mahjong variant and purpose of the text.

## Writing

Read the caller and the relevant target-language rules before changing a term. Code establishes what is implemented, not whether the rule or translation is correct. Preserve conditions, actors, objects, recipients, units and timing. Report a discrepancy instead of silently changing mechanics during a wording edit.

Write complete target-language sentences rather than translating an English sentence structure. Avoid ornate modifiers, promotional phrasing and redundant signposting. Do not omit head nouns to shorten text in any language, including in prose, headings, lists, table cells, code comments, buttons and tooltips. An apparently clear context or limited space does not justify the omission. Retain complete subjects, action objects, quantity units and logical connections. Give headings concrete subjects; avoid stock "从……到……" headings. Remove unnecessary content rather than compressing complete sentences into fragments.

Read a revised explanation with the surrounding paragraphs, not just as an isolated translation value. Keep the context needed to understand its subject, conditions and connection to the next sentence. If a detail no longer serves the section after editing, delete it instead of leaving an unexplained assertion.

Established names and abbreviations permitted under [Names and units](#names-and-units) are not head-noun omissions. Their permission applies only to the specified locale. Chinese uses `国标麻将`/`國標麻將`, `台湾麻将`/`台灣麻將` and `四川麻将`/`四川麻將`, not `国标`/`國標`, `台湾`/`台灣` or `四川` when naming the games. Japanese uses `台湾麻雀` and `四川麻雀`, not the place names alone. English uses Taiwanese mahjong, Sichuan mahjong and Riichi mahjong when naming those games. English may shorten them to Taiwanese, Sichuan and Riichi where every neighbouring item is a mahjong variant, such as a variant list or the title of a rules screen, because the context leaves no other reading. A sentence, a standalone title or any text that could be read as naming the place, the cuisine or the ruleset uses the full name. The place name Taiwan alone never names the game. Apply the same rule to other named objects: identify the face preset, back preset, replay file or Minecraft server when that is the subject or object of the sentence. Wrap or resize a control instead of dropping the head noun from its label, unless the control has a compact label that meets [Compact labels](#compact-labels). Preserve code identifiers and literal quotations, including existing UI labels, exactly; their spelling does not establish how to write new explanations or labels.

Rules use `自家`, `他家`, or a precise role such as the winner, discarder or dealer. Keep the reference player consistent; `上家`, `下家` and `对家/對家` are relative to that player. Direct operation instructions may address `你`. A tooltip explaining a rule still uses rule terminology. English uses natural role nouns rather than literal translations of `自家` and `他家`.

Do not make examples compulsory for scoring entries. Many definitions need only text. Add a diagram or worked example only when it explains something the text does not convey adequately. A generic winning shape does not explain timing, eligibility or the source of the winning tile.

## Locale conventions

| Locale | Formatting and register |
| --- | --- |
| `zh_cn` | No spaces between CJK text and ASCII letters, numbers or format arguments. Use `：`, `（）`, `……` and `“”`, not corner or straight quotes. Follow vanilla Simplified Chinese and integrated mods' official translations for blocks, items, subtitles and direct UI instructions. |
| `zh_tw` | Separate CJK text from ASCII letters, numbers and format arguments with spaces; fullwidth punctuation directly precedes an argument without a space. Use `「」`, `『』` and `（）`. Do not insert spaces between translated Chinese words. Write idiomatic Taiwan Traditional Chinese rather than character-converted Simplified Chinese, following vanilla Traditional Chinese and integrated mods' official translations for blocks, items, subtitles and direct UI instructions. |
| `ja_jp` | No spaces between kana/kanji and ASCII letters, numbers or format arguments. Use `「」`, `：`, `（）` and `／`. Use Japanese mahjong phrasing, not Chinese expressions converted character by character. Follow vanilla Japanese and integrated mods' official translations for blocks, items, subtitles and direct UI instructions. |
| `en_us` | Title Case for titles, labels and names; sentence case for descriptions. Use complete imperatives for operations and established loanwords in Riichi mahjong. Follow vanilla English for Minecraft objects, subtitle phrasing and direct UI instructions. English repository prose uses ASCII punctuation; quoted localized strings retain native punctuation. |

Do not use middle dots as generic interface separators. Use punctuation or separate lines appropriate to the language. Preserve argument types and their bindings when reordering a sentence. English `.one` and `.other` forms follow the displayed count. Quote variable player names where needed to make Traditional Chinese boundaries clear.

## Vanilla style

Interface text reads like the vanilla language file of its own locale. When an English sentence uses a colon, dash or period, the other locales keep their own punctuation. The conventions below were taken from the Minecraft 1.21.1 language files. Look up a comparable vanilla string before writing a kind of text that is not listed.

| Text | Convention |
| --- | --- |
| Labels, buttons, titles and option values | No final period. |
| Advancement descriptions | One sentence without a final period, such as `在床上睡觉以改变你的重生点` or `ベッドで眠り、リスポーン地点を設定する`. Japanese uses the plain form, English the imperative. |
| Chat, command and action bar messages | One sentence without a final period, such as `这张床已被占用`. Completed actions use `已……` in Chinese, `……しました` in Japanese and the past tense in English. |
| Tooltips that explain an option or a rule | Complete sentences with final periods, such as `提高UI控件的对比度。` |
| Subtitles | No final period. `zh_cn` puts a fullwidth colon between the source and the sound (`木桶：关闭`). The other locales write a short clause (`木桶關閉`, `樽が閉じる`, `Barrel closes`). |

A message or advancement description with several sentences keeps the period of every sentence.

**Colons.** Use a colon between a short label and its value, as in `规则：%s`, and before a list, an error detail or a URL that ends the text. Do not use a colon inside a sentence to introduce an explanation, a condition or an example. Write a second sentence, use parentheses, or start the example with `例如`, `たとえば` or `For example`. This also applies to handbook prose, Ponder captions and tooltips.

**Semicolons and dashes.** Chinese and Japanese vanilla text almost never uses them. Use a comma or start a new sentence.

**Addressing the player.** `zh_cn` uses `你`, never `您`. `zh_tw` vanilla text mixes `你` and `您`; MChjong uses `你` throughout. Japanese omits the pronoun and asks with `……してください`. Chinese requests start with `请/請`.

**Failures.** Say what cannot be done and, where it helps, what to do next: `无法……/無法……`, `……できません`, `cannot` or `could not`. English text does not use contractions.

**Length.** Most interface text is drawn on one line and ends in an ellipsis when it does not fit. Check a new or longer label in the narrowest screen that shows it, in every locale. Reword a text that does not fit without removing its head noun.

## Compact labels

Toolbars, member rows and collapsed panels can be too narrow for a full label. A control there may use a compact label stored under the same key with the suffix `.short`. The layout chooses it; it never replaces the full label in prose, tooltips or descriptions. A compact label is acceptable only when all of these hold:

1. The full label of the same control stays reachable on the same screen, as a tooltip, in the expanded state of the same panel, or as the heading of the surrounding group. Check this whenever a `.short` key is added.
2. It drops words that the surrounding screen already supplies, or it is a short form already established in that language and variant. Examples are `Leave` for Leave Room on a room screen, `余` for remaining tiles, a single Chinese character or kanji naming an action in the Chinese and Japanese locales, and the wind letters E, S, W and N. Do not coin a new abbreviation, and do not substitute a different word for the full label.
3. It keeps the meaning of the full label and differs from every other compact label on the same screen.
4. Single Latin letters are limited to the wind letters and to the Riichi mahjong automatic-play toggles, whose letters are established for that variant. New English labels use words.

Do not use a compact label as the name of a preset or scoring pattern, and do not use it inside a sentence.

## Leaving, ending and closing

Each of these effects has one name per language, and a control is named for its effect. Do not give two controls the same label when they do different things; in particular, Chinese `退出` and Japanese `退出` alone must not label both leaving the room and ending the match.

| Effect | `en_us` | `zh_cn` | `zh_tw` | `ja_jp` |
| --- | --- | --- | --- | --- |
| Leave the seat and keep the match paused | Stand Up | 起身离座 | 起身離座 | 席を立つ |
| Give up the seat in the lobby | Leave Room | 退出房间 | 退出房間 | 部屋を退出 |
| End a running match, after approval or by a sole player | End Match | 结束对局 | 結束對局 | 対局を終了 |
| Remove every member and close the room | Close Room | 解散房间 | 解散房間 | 部屋を解散 |
| Return from finished results to the lobby | Return to Room | 返回房间 | 返回房間 | 部屋に戻る |

Ending a match keeps completed hands and does not score the unfinished hand. Closing a room ends any active match first. Say which of these a confirmation will do, in its title, its explanation and its confirming button.

## Rule explanations

These rules apply to the Mahjong Handbook and to any text that explains a rule. The reference for tone and structure is the maintainer's article on [Japanese mahjong](https://mh.wdf.ink/wiki/%E6%97%A5%E6%9C%AC%E9%BA%BB%E5%B0%86). Each variant is still explained on its own terms; the article's comparisons with other variants are not a model for the handbook.

1. One entry explains one concept and carries that concept's name. Do not bundle unrelated concepts under a joint title such as calls, riichi and furiten.
2. Define a term before the text relies on it, in the same entry or an earlier one. A term that the rules use, such as ready hand, deposit, honba or the player who discarded the winning tile, needs a home entry that states what it is.
3. Open with the definition: the term in bold, then one sentence saying what it is. Give a Japanese-origin term's original form (kana, not romanization) at its first definition when the locale benefits. State the conditions in the following sentences.
4. State the base rule first. Then state each preset's or platform's difference directly after it, naming the preset in every sentence. Do not weave differences into the base rule, and do not make a whole entry out of differences unless it is the preset comparison.
5. One condition per sentence. Put the condition that decides the outcome first or in bold. Use a list for parallel cases, such as the kinds of furiten or the cases of a payment. When two rules contrast, say so in the sentence that introduces the second.
6. Describe a scoring pattern in this order: name, value, restriction (concealed hand only, value reduced after calling), definition, interaction with other patterns, edge cases. Add a diagram only when the text cannot show the shape.
7. Keep a formula and its worked example on the same page. When a rule has parallel numeric cases, list them instead of writing them as one sentence.
8. State a rule once. Other entries link to it instead of repeating it.
9. Break pages between paragraphs, never inside a single thought, and prefer shortening an entry to splitting it so that its conclusion lands on another page.

## Ponder scenes, equipment chapters and item tooltips

Separate static reference prose from animated captions and inventory hover hints so that each medium carries only what belongs there:

- **Item tooltips.** Pure table components and unlinked blocks that have no self-evident container state carry a single grey description line stating what they build or where they attach. Keep complete head nouns, and leave recipes, option lists and edge cases to the recipe viewer and handbook.
- **Ponder scenes.** Keep each Ponder caption to one visual beat (roughly 16-40 Chinese characters or 55-100 English characters) without a trailing period, and split two-step actions across consecutive keyframes with `...` (`……` in Chinese). Do not recite full crafting ingredient counts, enumerate every option in a screen or add worked examples when the scene already shows the items or controls. Use Title Case for `en_us` scene headers, and noun-phrase scene headers with polite `です・ます` captions in `ja_jp`. Keep fallback `en_us` strings in Ponder scene code synchronized with `en_us.json`, and never replace tile names in English prose with replay shorthand such as `5m`, `5p` or `5s`.
- **Equipment and playing chapters.** In the Mahjong Handbook's equipment and playing entries, mark the first mention of a physical item or block with `$(item)...$()`, reserving `$(bold)...$()` for interface options and rule terms. Reference registered key mappings through Patchouli's `$(k:...)` macro (`$(k:sneak)`, `$(k:mchjong.toggle_view)`, `$(k:mchjong.pass)`), while keeping literal names for screen-local keys that are not registered in Minecraft's key binds. Quote actual UI labels verbatim, and check spread page positions before referring to a facing or next page. In `zh_cn`, use `右击` for world interactions on blocks or entities and `点击“……”按钮` for screen controls.

## Chinese register

Chinese text uses standard modern written Chinese, the register of published rulebooks and software manuals: formal and concise, neither classical nor conversational, and consistent within a sentence.

- Prefer the written form of common words: `如何` rather than `怎么` or `怎样`, `是否` and `能否` rather than `是不是`, `有没有` or `能不能`, `无人` and `尚未` rather than `没有人` and `还没有`, and `此时` and `此后` rather than `这时` and `这以后`.
- Write conditions as `如果……，……`, `……时，……` or `如果……，则……`. Do not chain `就` through a sentence.
- Do not use classical forms that modern written Chinese no longer uses in free prose: `之` for `的` outside fixed compounds such as `之后` and `之和`, `乃`, `亦`, `皆`, `矣`, and a bare `此` before a noun such as `此台` (write `该台种` or `这一台`).
- Avoid conversational words: `就算`, `要么……要么`, `别人`, `啥`, `一下`, `弄`, `搞`, `东西`, and a sentence-final `了` that adds nothing.
- Avoid stiff officialese: `予以`, `加以`, `系`, `毋须`, `凡` and nominal phrases built on `进行`.
- Terms of art keep their established forms, such as `荣和`, `放铳`, `门前清`, `鸡和` and `错和`; register rules do not rename terms.

## Chinese scoring language

Describe the actual players and point changes. Do not mechanically translate payment, payer or payment amount as `付款`, `付款方` or `付款金额`, or use `赔付/賠付` as a universal substitute. `支付` and the MCR term `付分` are usable in an appropriate complete sentence; this is not a blanket prohibition on a verb.

Use the relevant roles and actions: `放铳者/放銃者` in Riichi mahjong, `点炮者` where appropriate in Sichuan mahjong, and `放枪者/放槍者` in Taiwanese mahjong. Explain who receives points, which other players contribute, and whether an amount applies to each player or to the total. Keep win scores, honba, deposits, kong income, refunds and penalties distinct. In Taiwanese mahjong, describe dealer additions by naming the relevant players rather than using "收款或付款的一方".

Chinese descriptions of Taiwanese mahjong use `胡牌`, `放槍`, `台`, `底`, `連莊` and `過水` in their locale-appropriate forms. Chinese descriptions of Riichi mahjong use `荣和/榮和`, `放铳/放銃`, `番` and `符`. Edit Simplified Chinese and Traditional Chinese separately rather than relying on character conversion.

## Names and units

### Game names

Use these names when identifying a mahjong variant. The abbreviation rules below apply separately to each language; an accepted English abbreviation does not authorize a shortened Chinese label.

| Context | Chinese | Japanese | English |
| --- | --- | --- | --- |
| Riichi mahjong | 立直麻将/立直麻將 | リーチ麻雀 | Riichi mahjong |
| Mahjong Competition Rules | 国标麻将/國標麻將 | 国際公式麻雀 | Mahjong Competition Rules; MCR |
| Sichuan mahjong | 四川麻将/四川麻將 | 四川麻雀 | Sichuan mahjong |
| Taiwanese mahjong | 台湾麻将/台灣麻將 | 台湾麻雀 | Taiwanese mahjong |
| Hong Kong mahjong | 香港麻将/香港麻將 | 香港麻雀 | Hong Kong mahjong |
| Zung Jung mahjong | 中庸麻将/中庸麻將 | 中庸麻雀 | Zung Jung mahjong |

The MCR scoring table follows the first edition of the World Mahjong Organization's Mahjong Competition Rules (December 2014), as implemented by the mcr-mahjong library. Some values differ from the 1998 trial rules; for example, Two Concealed Kongs is 8 points here and 6 in the 1998 rules. Say which edition the handbook follows when a reader could compare it with older rules. The Sichuan preset T/TFMJ 01-2024 is the group standard 《四川麻将竞赛规则》 (Rules of Sichuan Mahjong Competition), published in July 2024 by the Tianfu New Area Mahjong Sports Association (四川天府新区麻将运动协会). Give that title when the text introduces the preset.

Hong Kong mahjong follows the Hong Kong Mahjong Association's 《香港麻雀總例》 (2025). English may shorten the game to Hong Kong in a list of variants; the place name alone never names the game in prose, and Chinese and Japanese always keep `香港麻将`/`香港麻將`/`香港麻雀`. Pattern names follow the association's Chinese names, such as `平糊`, `对对糊`/`對對糊`, `坎坎糊`, `十八罗汉`/`十八羅漢` and `九子连环`/`九子連環`, with `幺` for terminals as in the other variants. Japanese uses the established Japanese name where the pattern has the same conditions (`混老頭`, `字一色`, `四暗刻`, `国士無双`) and otherwise keeps the Chinese name; `地糊` stays distinct from `地和`, whose conditions differ. The two parts of the association's `風牌` are named `门风`/`門風` (`自風`) and `圈风`/`圈風` (`場風`) so that a hand scoring both shows them apart. Chinese descriptions use `食糊`, `自摸`, `出铳`/`出銃` and `包牌` in their locale-appropriate forms.

Zung Jung mahjong follows Alan Kwan's Zung Jung Mahjong Scoring System v3.3. Its designer calls it `中庸麻雀` in Chinese; this project names the game like the other Chinese variants and mentions the original name where the handbook introduces it. English may shorten the game to Zung Jung in a list of variants. Pattern names follow the designer's English, Japanese and Chinese lists, with `幺` for terminals in Chinese as in the other variants and `么` in Japanese as in the designer's list. A winning hand without patterns is `鸡和/雞和` in Chinese and `チキンハンド` in Japanese. Zung Jung has no prevailing wind, so round labels count hands without naming a wind.

SBR is the English abbreviation of Sichuan Bloody Rules, the ruleset called `血战到底` in Chinese and `血戦到底` in Japanese. It is an English abbreviation only: like MCR, it does not replace the Chinese or Japanese name. English may use it for a ruleset, as in the preset MIL SBR 2025, and expands it on first mention in prose. Chinese and Japanese write `血战到底`/`血戰到底`/`血戦到底`, as in the preset `国际麻联血战到底2025`. A variant title, variant list entry or replay label names the game, so it is `四川麻将`/`四川麻將` or `四川麻雀` in Chinese and Japanese, and Sichuan (in a list of variants) or Sichuan mahjong in English, never `Sichuan SBR` or `四川SBR`.

English may use MCR in prose, headings, tables and interface labels. Expand it to Mahjong Competition Rules on first mention when introducing the term; do not mechanically expand every occurrence. Chinese names the game `国标麻将`/`國標麻將` in all these contexts. Neither `国标`/`國標` nor MCR replaces the Chinese name.

Japanese keeps `国際公式麻雀` as this project's variant label. The established terms `国際公式ルール` and `中国麻将`, used by the [Japan Mahjong Sports Association](https://jmsa.jp/about/), are also suitable in explanations that identify this ruleset. They do not name every form of Chinese mahjong. Introduce `国際公式麻雀（MCR）` before using MCR in the same explanation; standalone variant labels retain `国際公式麻雀`.

Established Japanese short forms are different from arbitrary truncations. `三麻`, `四麻`, `三人打ち` and `四人打ち` can describe player-count modes in an identified mahjong context, as in [SEGA's rule headings](https://sega-mj.com/players/gameguide/manual/rule/rule_b/). They do not justify calling `台湾麻雀` merely `台湾`, or `四川麻雀` merely `四川`. Keep `リーチ麻雀` when naming that game, while `リーチ` remains its action label and `立直` its scoring name. Similarly, do not truncate `国際公式麻雀` to `国際公式` or `中国`.

Washizu mahjong is a Riichi mahjong rule preset, not a variant. It is named `鹫巢麻将`/`鷲巢麻將` in Chinese, `鷲巣麻雀` in Japanese and Washizu mahjong in English prose (Washizu Mahjong in labels). Never shorten it to `鹫巢`/`鷲巢`/`鷲巣` or Washizu. The handbook names its source, the manga *Akagi* (`斗牌传说`/`鬥牌傳說`, `アカギ`), where it introduces the preset; other text does not use the manga's characters or story. Its terms are:

| Concept | Chinese | Japanese | English |
| --- | --- | --- | --- |
| Team that issues the challenge | 挑战方/挑戰方 | 挑戦側 | challenger team |
| Team that accepts it | 应战方/應戰方 | 応戦側 | defender team |
| Leading player of a team | 主将/主將 | 主将 | captain |
| Other player of a team | 搭档/搭檔 | 相方 | partner |
| Points a team can lose | 赌注/賭注 | 賭け金 | stake |
| Hanchan played in a row | 连战/連戰 | 連戦 | series |
| Transparent tile | 玻璃牌 | ガラス牌 | glass tile |
| Fourth tile of each kind | 普通牌 | 普通の牌 | opaque tile |
| Bag that replaces the wall at an ordinary mahjong table | 摸牌袋 | 牌袋 | tile bag |

A role label that stands alone names the team as well, as in `挑战方主将` or Defender Partner.

### Scoring units

The scoring category, its numerical value and the resulting score change are different quantities. Identify which one a field represents before translating it.

| Context | Chinese | Japanese | English |
| --- | --- | --- | --- |
| Scoring in Riichi mahjong | 役/役种, 番, 符, 点 | 役, 飜, 符, 点 | yaku, han, fu, points |
| MCR scoring | 番种, 番值; 分 for points | 役, 点 | scoring patterns, points |
| Scoring in Sichuan mahjong | 番 and 分 | 飜 and 点 | fan and points |
| Scoring in Taiwanese mahjong | 台种/台種, 台, 底 | 役, 台, 底 | tai patterns, tai, base |
| Scoring in Hong Kong mahjong | 番种/番種, 番; 分 for points | 役, 飜, 点 | patterns, faan, points |
| Scoring in Zung Jung mahjong | 和种/和種; 分 for points | 役, 点 | patterns, points |

In Chinese descriptions of MCR, `8番起和` states the minimum qualification, while `合计8分` can describe a scoring total. A code identifier containing `fan` does not determine the displayed unit. Chinese counts players' points as `点/點` in Riichi mahjong and as `分` in the other variants. Use Japanese `飜` for the applicable scoring units, while preserving the unrelated character `番` in `手番`, `番号` and `無番和`.

### Tiles, hands and rounds

The English words hand, ready and round have several meanings in this project. Distinguish the player's tiles and game state from room preparation and match progression when choosing a translation.

| Context | Chinese | Japanese | English |
| --- | --- | --- | --- |
| Ordinary tile suits | 万/萬, 筒, 索 | 萬, 筒, 索 | Characters, Circles, Bamboo |
| Tile groups | 顺子/順子, 刻子, 对子/對子 | 順子, 刻子, 対子 | sequence, triplet, pair; chow/pung in MCR |
| Closed hand | 门前清/門前清 | 門前 | closed hand |
| Ready hand | 听牌/聽牌 | 聴牌 | tenpai in Riichi mahjong; ready hand in other variants |
| Ready declaration in Taiwanese mahjong | 报听/報聽 | 聴牌宣言 | Declare Ready |
| Room readiness | 已准备/已準備 | 準備完了 | Ready |

Honors include both wind tiles and dragon tiles. Use Dragons only for the three dragon types, not for the whole honor-tile category.

A hand of play is `局` in Japanese. Chinese descriptions use `一局` in Riichi mahjong, Taiwanese mahjong, Hong Kong mahjong and Zung Jung mahjong, and `一盘/一盤` in MCR. One rotation of dealer positions is a round: Chinese descriptions use `场/場` in Riichi mahjong and `圈` in MCR, Taiwanese mahjong and Hong Kong mahjong. A complete MCR match is formally `一局`. Elsewhere count matches as `一次对局/一次對局` or `一场对局/一場對局`, not `一局对局/一局對局`. Competition rules for Sichuan mahjong use `副` for one hand. Resolve the counter before translating a field named `hand`, `round` or `game`. Honba in Riichi mahjong and dealer repeats in Taiwanese mahjong are not interchangeable. Neither refers to a riichi deposit.

### Wins on the last tile

The same name covers different wins in different variants, so never copy the definition of `海底捞月/海底撈月` from one variant to another. State in each definition whether the win is by self-draw or on a discard.

| Variant | Self-draw on the last tile of the wall | Win on the discard that follows |
| --- | --- | --- |
| Riichi mahjong | 海底摸月 | 河底捞鱼/河底撈魚 |
| MCR | 妙手回春 | 海底捞月/海底撈月 |
| Sichuan mahjong | 海底捞月/海底撈月 | 海底捞月/海底撈月 |
| Taiwanese mahjong, Zung Jung mahjong | 海底捞月/海底撈月 | 河底捞鱼/河底撈魚 |
| Hong Kong mahjong | 海底捞月/海底撈月 | No scoring pattern |

Riichi mahjong counts neither replacement tiles nor the dead wall as the last tile, and Taiwanese mahjong does not count reserved tiles. In Hong Kong mahjong the last tile may be a replacement draw. A control that covers both wins, such as the calculator option, shows the name that matches the variant and the winning method. Text shared by all variants, such as an advancement, describes the last tile of the wall instead of using one of these names.

## Red tiles and dora

| Meaning | `zh_cn` | `zh_tw` | `ja_jp` | `en_us` |
| --- | --- | --- | --- | --- |
| Generic red-tile option | 赤宝牌 | 赤寶牌 | 赤ドラ | Red Fives |
| Red-tile scoring bonus | 赤宝牌 | 赤寶牌 | 赤ドラ | Red Dora |
| A particular red five | 赤五万/赤五筒/赤五索 | 赤五萬/赤五筒/赤五索 | 赤五萬/赤五筒/赤五索 | Red Five of Characters, Red Five of Circles, Red Five of Bamboo |
| Dora indicator | 宝牌指示牌 | 寶牌指示牌 | ドラ表示牌 | Dora Indicator |
| Ura dora | 里宝牌 | 裏寶牌 | 裏ドラ | Ura Dora |
| Kan dora | 杠宝牌 | 槓寶牌 | カンドラ/槓ドラ | Kan Dora |
| North extraction | 拔北 | 拔北 | 北抜き | Extract North |
| Extracted-North bonus | 拔北宝牌 | 拔北寶牌 | 抜きドラ | North Dora |

Do not use standalone `赤五` as the generic category in Chinese. Keep the valid specific tile names and `tile.mchjong.red = 赤%s`. `三赤/四赤` requires an already identified red-tile option. Japanese `赤五` remains valid. Keep `裏寶牌` as the project's term without replacing ordinary Traditional Chinese `裡` elsewhere.

Dora is a bonus, not a qualifying yaku. North extraction is not a kan. Permission to win on an extraction, Chankan eligibility and replacement-win eligibility are separate preset rules. Kanburi is an award for winning on another player's discard after a kan; it is not Rinshan Kaihou. Do not derive these conditions from their similar names.

## Japanese wording

Use `リーチ`, `チー`, `ポン`, `カン`, `ロン` and `ツモ` for action labels, while scoring names retain forms such as `立直` and `門前清自摸和`. Quoted controls must match their actual labels. Use `自家`, `他家`, `親`, `子`, `和了者` and `放銃者` for rules; subjectless instructions are often suitable for direct operations.

Use `手牌` for a player's tiles, `牌姿/牌形` for a tile arrangement, `配牌` for the initial deal and `和了牌` for the winning tile. In discard explanations, `打牌` names the action, `捨て牌` the discarded tile and `河` the discard area. Distinguish `手出し`, a discard from the existing hand, from `ツモ切り`, discarding the new draw.

A `面子` need not be exposed. A collection containing both called melds and concealed kans can be labelled `副露・暗槓`; calling the whole collection `副露` would obscure that distinction. Similarly, use `大明槓` for a kong made from a discard, `加槓` for adding to a called triplet, and `暗槓` for a concealed kong. `食い下がり` describes the reduction in a yaku's value after calling, whereas `食い替え` concerns which tile may be discarded after a call.

When translating hand-analysis displays, distinguish `向聴数` (distance to readiness), `待ち牌` (winning tile types), `有効牌/受け入れ` (improving tiles) and `残り枚数` (remaining copies). A structurally ready hand can still lack a qualifying yaku or be blocked from ron, so do not use `役なし`, `ノーテン` and `振聴` interchangeably. Match counters to the displayed quantity: `枚` for physical tiles, `種類` for tile types, `組` for meld groups, `本` for point sticks, `人` for players and `位` for ranks.

Japanese settlement text can naturally use `支払う`, `受け取る` and `返す`; the Chinese guidance above is not a prohibition on these Japanese verbs. Specify the players involved, using `各/それぞれ` for each player's amount and `合計` for the total. A result heading such as `点数の増減` describes changes in players' scores, not the value of the winning hand alone.

## Variant-specific names

Keep each variant's registered names when discussing combinations or exclusions. Identical-looking names do not establish identical rules. In particular:

| Distinction | Project convention |
| --- | --- |
| English call names | Riichi mahjong keeps the Japanese loanwords Chi, Pon and Kan. MCR, Sichuan mahjong, Taiwanese mahjong, Hong Kong mahjong and Zung Jung mahjong use Chow, Pung and Kong, the terms of the official English MCR rules and of English guides to Taiwanese mahjong, even where a source's English writes kan. Do not write Chi or Pong for the Chinese variants. |
| Chinese sequence-pair names | 一杯口/二杯口; Japanese uses 一盃口/二盃口 |
| Nine Gates | Riichi mahjong uses 九莲宝灯/九蓮寶燈 in Chinese and 九蓮宝燈 in Japanese. MCR uses 九連宝灯 in Japanese. |
| Seven Pairs | Riichi mahjong uses 七对子/七對子 in Chinese and 七対子 in Japanese. MCR uses 七对/七對 in Chinese and 七対 in Japanese. Sichuan mahjong uses 七対子 in Japanese. |
| All Pungs | Chinese names are 对对和/對對和 in Riichi mahjong, 碰碰和 in MCR and 碰碰胡 in Taiwanese mahjong. Japanese uses 碰碰和 in MCR and 対々和 in Sichuan mahjong and Taiwanese mahjong. |
| Last-tile names | Riichi mahjong uses 海底摸月 and 河底捞鱼/河底撈魚. MCR uses 妙手回春, 海底捞月/海底撈月 and 和绝张/和絕張 for distinct winning circumstances. |
| Pinfu and single waits | 平和 in Riichi mahjong, 平和 in MCR and 平胡 in Taiwanese mahjong follow their own conditions. 独听/獨聽 in Taiwanese mahjong means one winning tile kind, not necessarily a pair wait or one remaining copy. |
| MCR Japanese names | Preserve 一般高, 圏風刻, 門風刻, 坎張, 単釣将, 大于五, 小于五, 五門斉 and 四帰一 |
| MCR Japanese dragon names | 清竜, 花竜, 組合竜, 三色双竜会 and 一色双竜会 use 竜 |
| MCR Japanese terminal names | Preserve 断么, 全帯么, 混么九, 清么九 and 十三么 rather than substituting names from Riichi mahjong. |
| Robbing a kong | MCR uses 搶槓和 in Traditional Chinese and 槍槓和 in Japanese. Japanese uses 搶槓和 in Sichuan mahjong and 搶槓 in Taiwanese mahjong. |
| Japanese labels in Sichuan mahjong | Preserve 血戦到底, 定缺, 根/槓/帯根, 槓上花, 槓上砲, 查大叫, 呼叫転移 and 花猪 within the applicable preset. |
| Flower terminology in Taiwanese mahjong | Chinese uses 门花/門花 for seat flowers. Japanese uses 正花 for seat flowers and 花牌セット for flower sets. Flower wins are distinct from replacement-tile wins. |
| Passed-win restrictions | 過水 has different triggers and clearing events in Sichuan mahjong and Taiwanese mahjong. Neither restriction is equivalent to 振聴 in Riichi mahjong. |

Keep `坎張` and `斷幺` in Traditional Chinese descriptions of the corresponding MCR patterns. Do not normalize spellings across variants. In Japanese descriptions of Taiwanese mahjong, `独聴`, `聴牌宣言`, `門前自摸` and `花牌和了` retain their separate meanings. The Japanese name `海底撈月` also refers to different winning circumstances in MCR, Sichuan mahjong and Taiwanese mahjong.
