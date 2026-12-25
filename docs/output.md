# 出力の形式

README の「使い方」の続き。実機で取った記録が [examples](examples/) にある。0.1.0 で取ったものなので、後から足した項目と種類は入っていない。

## ファイル

| ファイル | 内容 |
| --- | --- |
| `events.jsonl` | 出来事。起きるたびに1行 |
| `samples.jsonl` | 定期的に取った状態。プレイヤーごとに1行 |
| `tracks.jsonl` | 細かい間隔で取った動きと体力。変わったときだけ1行 |
| `recorder.json` | 記録の状態と、欠けの有無 |

前回までの起動回では、`.jsonl` が gzip で圧縮した `.jsonl.gz` になる（[設定](config.md#古い記録の圧縮と削除)）。中身は変わらない。

JSONL は UTF-8 で、1行に1つの JSON を書く。既にある行は書き換えない。同じフォルダで起動し直したときや `/reload` のときは、続きに追記する。強制終了で行の途中までしか書けていなければ、その断片を取り除き、`dropped` に数えてから続ける。続きを書かなければ断片は残るので、読む側は、強制終了した記録の最後の行が途中で切れていることに備える。

## 記録の保証

- 出来事は、起きてから1秒以内にファイルへ書く。サーバーを強制終了しても、それより前の行は読める
- 正常に停止するときは、残りを全部書いてから止まる。10 秒で書き切れなければ、残りを `dropped` に数え、`state` を `failed` にする
- 書き込みに失敗したら、間を空けてやり直す。待っている行が上限を超えたら捨てて数え、サーバーは止めない
- `session_start` はそのセッションのほかの行より先に、`session_end` は最後に書く。強制終了したセッションには `session_end` がない
- ほかのプラグインが取り消した出来事は記録しない

## 互換性

- 行に新しい項目や種類を足すときは、`v` を変えない。読む側は、知らない項目と種類を無視する
- 項目を消すときや、意味を変えるときは、`v` を上げる
- `recorder.json` と設定ファイルは、同じ決まりで `schema` を使う

## 共通の項目

```json
{"v":1,"instance":"5c961c380ecb","seq":42,"at":"2026-12-26T02:32:40.120+09:00","tick":431,"type":"block_break","player":{"uuid":"a3ed28af-f8c4-3716-8747-f0cacbac5ba1","name":"Kai"},"session":"7c0e12ab34cd","gamemode":"survival","pos":{"world":"minecraft:overworld","x":0.5,"y":64.0,"z":0.5},"block":{"type":"minecraft:stone","x":1,"y":63,"z":0},"tool":"minecraft:iron_pickaxe","ticks":8}
```

| 項目 | 内容 |
| --- | --- |
| `v` | 形式の版 |
| `instance` | プラグインが有効になるたびに変わる ID |
| `seq` | `instance` の中で、ファイルごとに 1 から増える番号。捨てた行の番号は飛ぶ |
| `at`、`tick` | 起きた時刻。クリックの結果を待ってから書く行があるので、`seq` の順と前後することがある |
| `type` | 行の種類 |
| `activity` | している行動。コマンドで知らされている間だけ付く |
| `player`、`session`、`gamemode`、`pos` | 誰が、どのセッションで、どこにいたか。`tracks.jsonl` は `session` と `pos` だけ。`explosion`、`block_burn`、`entity_block_break` は `pos`（起きた場所）だけ。`server_load` はどれもない |

ブロックやアイテムなどの種類は `minecraft:stone` のようなキーで書く。分からない値は `null` にする。

## 出来事

| `type` | いつ | 固有の項目 |
| --- | --- | --- |
| `session_start` | 参加した | `firstJoin`（このワールドに初めて参加したか）、`alreadyOnline`、`inventory`（そのときの持ち物）、`effects`（そのときのステータス効果）、`ip`（設定で有効にしたときだけ） |
| `session_end` | 退出した | `reason`、`totals` |
| `totals` | 一定の間隔 | `totals` |
| `death` | 死亡した | `damageType`、`messageKey`（死亡文の翻訳キー）、`message`（英語の死亡文）、`killer`、`direct`（直接当たったもの）、`weapon`、`keptInventory`、`drops`（落とした物）、`environment`、`nearby` |
| `kill` | プレイヤーが生き物を倒した | `victim`、`weapon`、`damageType`、`byPlayer`（最後の一撃がプレイヤーのものか） |
| `damage` | ダメージを受けた | `amount`（軽減後）、`damageType`、`attacker`、`direct`、`health`、`nearby` |
| `mob_target`、`mob_target_end` | モブに狙われ始めた、狙われなくなった | `mob`、`distance`、`reason`、`ticks`（狙われていた長さ。`mob_target_end` だけ） |
| `effect` | ステータス効果が付いた、強さが変わった | `effect`、`level`、`durationTicks`、`reason`、`causer` |
| `effect_end` | ステータス効果が終わった | `effect`、`level`、`reason` |
| `attack` | 生き物にダメージを与えた | `victim`、`amount`、`damageType`、`weapon` |
| `shoot` | 矢や雪玉などを放った | `projectile`、`weapon` |
| `block_break` | ブロックを壊した | `block`、`tool`、`ticks`（掘っていた長さ） |
| `block_break_abort` | 掘るのを途中でやめた | `block`、`tool`、`ticks`、`reason` |
| `block_place` | ブロックを置いた | `block` |
| `explosion` | 爆発がブロックを壊した | `entity` か `block`（爆発したもの）、`causer`、`blocks`（壊れたブロックすべて） |
| `block_burn` | ブロックが燃え尽きた | `block`、`fire`（燃え移った元の火） |
| `entity_block_break` | プレイヤー以外のモブや飛び道具が、ブロックをなくした | `entity`、`causer`、`block` |
| `interact` | 右クリックした | `action`（`block`、`entity`、`item`）、`hand`、`item`、`block`、`entity` |
| `craft` | 作成、かまどの取り出し、取引 | `item`、`count`、`via` |
| `enchant` | エンチャントテーブルで付与した | `item`、`enchants`、`requiredLevel`、`cost`（消費したレベル） |
| `anvil` | 金床で作業した | `inputs`、`result`、`cost` |
| `grindstone` | 砥石で作業した | `inputs`、`result` |
| `consume` | 食べた、飲んだ | `item` |
| `item_pickup`、`item_drop` | アイテムを拾った、捨てた | `item`、`count` |
| `inventory_change` | 持ち物の枠が変わった。耐久値だけの変化は除く | `slot`、`from`、`to` |
| `container_open`、`container_close` | チェストやかまどなどを開いた、閉じた | `container`、`block`、`entity` |
| `container_change` | 入れ物の中身を動かした | `container`、`block`、`entity`、`changes` |
| `advancement` | 進捗を達成した | `advancement`、`announced`（画面に出る進捗か） |
| `gamemode_change` | ゲームモードが変わった | `from`、`to`。共通の項目の `gamemode` は `from` と同じ |
| `teleport` | 瞬間移動した | `from`、`to`、`reason`。共通の項目の `pos` は `from` と同じ |
| `world_change` | ディメンションを移動した | `from`、`to` |
| `respawn` | 復活した | `reason` |
| `chat` | チャットを送った | `message` |
| `mark` | [コマンド](config.md#目印と行動を書き込む)で目印を書き込んだ | `label`、`data`（付けた JSON。なければ `null`） |
| `activity` | コマンドで行動を切り替えた | `from`、`to`、`ticks`（`from` を続けていた長さ） |
| `server_load` | 一定の間隔。誰も参加していないときは書かない | `tps`、`mspt`、`slowTicks`、`players`（人数） |

共通の項目を除いた例:

```json
{"type":"session_start","firstJoin":false,"alreadyOnline":false,"inventory":[{"slot":0,"item":"minecraft:iron_pickaxe","count":1},{"slot":9,"item":"minecraft:oak_planks","count":12}],"effects":[{"effect":"minecraft:night_vision","level":1,"durationTicks":3120}]}
{"type":"session_end","reason":"disconnected","totals":{"playTicks":2343,"distanceCm":{"walk":3806,"sprint":18433},"damageDealt":11.0,"damageTaken":0.0,"mobKills":0,"playerKills":1,"deaths":1}}
{"type":"totals","totals":{"playTicks":164,"distanceCm":{"walk":63,"sprint":0},"damageDealt":0.0,"damageTaken":0.0,"mobKills":0,"playerKills":0,"deaths":0}}
{"type":"death","damageType":"minecraft:arrow","messageKey":"death.attack.arrow","message":"Kai was shot by Skeleton","killer":{"type":"minecraft:skeleton"},"direct":"minecraft:arrow","weapon":"minecraft:bow","keptInventory":false,"drops":[{"item":"minecraft:iron_pickaxe","count":1,"enchants":{"minecraft:unbreaking":1}},{"item":"minecraft:oak_planks","count":12,"enchants":{}}],"environment":{"time":15230,"isDay":false,"weather":"clear","light":{"sky":15,"block":0}},"nearby":[{"type":"minecraft:skeleton","x":31.061,"y":-59.035,"z":1.51,"health":15.41}]}
{"type":"kill","victim":{"type":"minecraft:cow"},"weapon":"minecraft:bow","damageType":"minecraft:arrow","byPlayer":true}
{"type":"damage","amount":1.0,"damageType":"minecraft:on_fire","attacker":null,"direct":null,"health":6.17,"nearby":[]}
{"type":"mob_target","mob":{"type":"minecraft:zombie","id":"0c5b0a52-2b0e-4d0e-9d1c-6c1f6f1f2a11","x":10.5,"y":-60.0,"z":0.5},"distance":10.0,"reason":"closest_player"}
{"type":"mob_target_end","mob":{"type":"minecraft:zombie","id":"0c5b0a52-2b0e-4d0e-9d1c-6c1f6f1f2a11","x":1.9,"y":-60.0,"z":0.5},"distance":1.4,"reason":"mob_death","ticks":143}
{"type":"effect","effect":"minecraft:regeneration","level":2,"durationTicks":100,"reason":"food","causer":null}
{"type":"effect_end","effect":"minecraft:regeneration","level":2,"reason":"expiration"}
{"type":"attack","victim":{"type":"minecraft:pig"},"amount":1.0,"damageType":"minecraft:player_attack","weapon":null}
{"type":"shoot","projectile":"minecraft:snowball","weapon":"minecraft:snowball"}
{"type":"block_break","block":{"type":"minecraft:spruce_log","x":2,"y":76,"z":8},"tool":null,"ticks":60}
{"type":"block_break_abort","block":{"type":"minecraft:stone","x":2,"y":70,"z":8},"tool":"minecraft:wooden_pickaxe","ticks":9,"reason":"aborted"}
{"type":"block_place","block":{"type":"minecraft:crafting_table","x":1,"y":72,"z":8}}
{"type":"explosion","entity":{"type":"minecraft:creeper"},"block":null,"causer":null,"blocks":[{"type":"minecraft:oak_planks","x":99,"y":-60,"z":99},{"type":"minecraft:grass_block","x":100,"y":-61,"z":100}]}
{"type":"block_burn","block":{"type":"minecraft:oak_leaves","x":104,"y":-56,"z":96},"fire":{"type":"minecraft:fire","x":104,"y":-55,"z":96}}
{"type":"entity_block_break","entity":{"type":"minecraft:ravager"},"causer":null,"block":{"type":"minecraft:oak_leaves","x":104,"y":-60,"z":99}}
{"type":"interact","action":"block","hand":"hand","item":null,"block":{"type":"minecraft:anvil","x":22,"y":-60,"z":-1},"entity":null}
{"type":"craft","item":"minecraft:oak_planks","count":80,"via":"crafting_table"}
{"type":"enchant","item":"minecraft:diamond_pickaxe","enchants":{"minecraft:unbreaking":1},"requiredLevel":1,"cost":1}
{"type":"anvil","inputs":[{"item":"minecraft:iron_sword","count":1,"enchants":{}},{"item":"minecraft:enchanted_book","count":1,"enchants":{"minecraft:sharpness":3}}],"result":{"item":"minecraft:iron_sword","count":1,"enchants":{"minecraft:sharpness":3}},"cost":3}
{"type":"grindstone","inputs":[{"item":"minecraft:iron_sword","count":1,"enchants":{"minecraft:sharpness":3}}],"result":{"item":"minecraft:iron_sword","count":1,"enchants":{}}}
{"type":"consume","item":"minecraft:golden_apple"}
{"type":"item_pickup","item":"minecraft:spruce_log","count":2}
{"type":"item_drop","item":"minecraft:oak_planks","count":4}
{"type":"inventory_change","slot":0,"from":null,"to":{"item":"minecraft:spruce_log","count":2}}
{"type":"container_open","container":"chest","block":{"type":"minecraft:chest","x":18,"y":-60,"z":1},"entity":null}
{"type":"container_change","container":"chest","block":{"type":"minecraft:chest","x":18,"y":-60,"z":1},"entity":null,"changes":[{"item":"minecraft:stone","delta":64}]}
{"type":"container_close","container":"chest","block":{"type":"minecraft:chest","x":18,"y":-60,"z":1},"entity":null}
{"type":"advancement","advancement":"minecraft:story/mine_stone","announced":true}
{"type":"gamemode_change","from":"survival","to":"spectator"}
{"type":"teleport","from":{"world":"minecraft:overworld","x":0.5,"y":-60.0,"z":0.5},"to":{"world":"minecraft:overworld","x":0.438,"y":-59.951,"z":41.312},"reason":"ender_pearl"}
{"type":"world_change","from":"minecraft:overworld","to":"minecraft:the_nether"}
{"type":"respawn","reason":"death"}
{"type":"chat","message":"こんにちは"}
{"type":"mark","label":"plan_failed","data":{"goal":"iron_pickaxe","reason":"鉄が見つからない"}}
{"type":"activity","from":"hunt","to":"cook","ticks":812}
{"type":"server_load","tps":20.0,"mspt":{"avg":3.21,"p95":5.8,"max":14.02},"slowTicks":0,"players":4}
```

- `session_end` の `reason`: `disconnected`、`kicked`、`timed_out`、`erroneous_state`、`server_stop`（停止）、`plugin_disable`（`/reload` など）
- `alreadyOnline`: 記録を始めたときに、既に参加していたか。そのときの `firstJoin` は `null`
- `inventory`: 参加したときの持ち物。続く `inventory_change` を順に当てはめると、その時々の持ち物が分かる。`slot` は 0〜8 がホットバー、9〜35 がインベントリ、36〜39 が足から頭までの防具、40 がオフハンド。空の枠は書かない
- `totals`: セッションの開始からの累計。`distanceCm` は、サーバーの統計にある移動手段がすべて入る。ダメージはハート半分を 1 とする。途中で統計を減らされた項目は、その後 `null` になる
- `killer`、`attacker`、`victim`、`entity`、`causer`: 種類（`type`）を書く。プレイヤーなら `uuid` と `name` も付ける
- `drops`: 持ち物の枠ごとに書く。何も落とさなければ `[]`。落ちずに消える物（「消滅の呪い」が付いた物）と、シュルカーボックスなどの中身は含まない。死亡時に落とした物は、`item_drop` には書かない
- `environment`: 周りの様子
  - `time`: 0〜23999 の時刻。0 が朝、6000 が正午、18000 が真夜中
  - `isDay`: 空が明るいか。日中でも、雷雨で暗ければ `false`
  - `weather`: `clear`、`rain`、`thunder`。雨の降らないバイオームでも、ワールドの天気を書く
  - `light`: 目の高さの明るさ（0〜15）。`sky` は空から届く分で、夜でも下がらない。`block` は松明などの分
  - ネザーのように昼夜のないディメンションでは、`time`、`isDay`、`weather` が `null`
- `nearby`: 周囲 16 ブロックの生き物を、近い順に 16 体まで。設定で記録しないスペクテイターは入れない
- `causer`: ポーションを投げた相手、効果を付けたモブ、TNT やクリーパーに着火した相手、エンドクリスタルを攻撃した相手、飛び道具を放った相手。分からなければ `null`
- `explosion`: 1回の爆発を1行にする。ベッドやリスポーンアンカーが爆発したときは `entity` が `null` になり、爆発したもの自体は `block` にだけ書く。ほかのプラグインが起こした爆発では、両方とも `null` になることがある
- `damage` の `health`: ダメージを受ける前の体力
- `mob_target` の `mob`: `id` は個体の UUID。同じ `id` の `mob_target` と `mob_target_end` が対になる
- `mob_target` の `reason`: 狙い始めた理由。`closest_player`（近くにいた）、`target_attacked_entity`（攻撃された仕返し）など、[Paper の TargetReason](https://jd.papermc.io/paper/org/bukkit/event/entity/EntityTargetEvent.TargetReason.html) を小文字にしたもの
- `mob_target_end` の `reason`: 次のどれか
  - `target_died`、`session_end`: 狙われていた人が死亡した、退出した
  - `mob_death`、`mob_despawn`、`mob_unload`、`mob_explode` など: モブが倒れた、消えた
  - そのほか: 狙いを外した理由（`forgot_target` など）か、別の人を狙い始めた理由
- `effect` の `level`: 1 から数えた強さ。`durationTicks` は残り時間で、切れない効果なら `null`
- `effect` の `reason`: `food`、`potion_drink`、`potion_splash`、`attack`、`beacon`、`command` など、[Paper の Cause](https://jd.papermc.io/paper/org/bukkit/event/entity/EntityPotionEffectEvent.Cause.html) を小文字にしたもの。`effect_end` では `expiration`（時間切れ）、`milk`、`death` など
- `effect` は、同じ強さで掛け直されて時間が延びただけなら書かない。終わった時は `effect_end` で分かる
- `effect_end` は、退出では書かない。残っている効果は、次の `session_start` の `effects` に入る
- `block_break` の `ticks`: 掘り始めてから壊れるまで。すぐに壊れたら `0`、クリエイティブモードのように掘らずに壊したら `null`
- `block_break_abort` の `reason`: `aborted`（やめた）、`switched`（やめたと伝えずに、別のブロックを掘り始めた）、`death`、`session_end`
- `block_break_abort` の `ticks`: 掘っていた長さ。やめたことが伝わらないまま時間が過ぎても、掘り終わるはずの長さまでしか数えない
- `container_change` の `delta`: 入れたら正、出したら負
- `activity`: 何もしていなければ、`from` や `to` は `null`。退出したときは、`session_end` の前に `to` が `null` の行を書く。共通の項目の `activity` は `from` と同じ
- `server_load`: 前の行からの負荷。`tps` は1秒あたりの tick の数で、20 が正常。`mspt` は 1 tick の処理にかかったミリ秒の平均（`avg`）、95 パーセンタイル（`p95`）、最大（`max`）。`slowTicks` は 50 ミリ秒を超えた tick の数
- `teleport` の `reason`: `ender_pearl`、`consumable_effect`（コーラスフルーツなど）、`nether_portal`、`end_portal`、`command`、`plugin`、`dismount`（乗り物から降りた）など、[Paper の TeleportCause](https://jd.papermc.io/paper/org/bukkit/event/player/PlayerTeleportEvent.TeleportCause.html) を小文字にしたもの。別のディメンションへ移ったときは、続けて `world_change` も書く。復活は `respawn` だけに書く
- `respawn` の `pos`: 復活した場所。別のディメンションで復活したときは、先に `world_change` も書く

## craft の via

| `via` | 場所 |
| --- | --- |
| `inventory` | 手元の 2×2 |
| `crafting_table` | 作業台 |
| `furnace`、`blast_furnace`、`smoker` | 完成品の取り出し |
| `merchant` | 村人や行商人との取引 |
| `stonecutter`、`smithing`、`loom`、`cartography` | 石切台、鍛冶台、機織り機、製図台 |
| `null` | 判別できない |

1回のクリックでまとめて作った分は1行にする。同じ tick の中で続けてクリックした分は、別の行になる。

## samples.jsonl

```json
{"type":"sample","pos":{"world":"minecraft:overworld","x":2.5,"y":-60.0,"z":7.5,"yaw":0.0,"pitch":0.0},"health":20.0,"maxHealth":20.0,"food":20,"saturation":5.0,"xpLevel":0,"xpProgress":0.0,"environment":{"time":1204,"isDay":true,"weather":"clear","light":{"sky":15,"block":0}}}
```

設定の `samples.fields` で選んだ項目だけを書く。誰も参加していないときは書かない。

| `fields` の値 | 書く項目 |
| --- | --- |
| `position` | `pos`（`yaw` と `pitch` を含む） |
| `health` | `health`、`maxHealth` |
| `food` | `food`、`saturation` |
| `xp` | `xpLevel`、`xpProgress`（0〜1） |
| `environment` | `environment`。中身は[出来事](#出来事)の `death` と同じ |
| `inventory` | `inventory`。例: `[{"slot":0,"item":"minecraft:stone","count":12}]`。空の枠は書かない |

## tracks.jsonl

```json
{"v":1,"instance":"5c961c380ecb","seq":3,"at":"2026-12-26T02:32:17.804+09:00","tick":307,"type":"track","session":"7c0e12ab34cd","pos":{"world":"minecraft:overworld","x":-0.5,"y":-60.0,"z":-0.5,"yaw":90.0,"pitch":0.0},"input":"WR","state":["sprinting","on_ground"],"held":"minecraft:stone_sword","vehicle":null,"health":17.5,"food":18}
```

- 行がない間は、前の行の状態が続いている。ただし、設定で[スペクテイター](config.md#スペクテイター)を記録しないときは、スペクテイターモードの間も行がない。区間は `gamemode_change` で分かり、戻ると必ず1行書く
- `input`: 押しているキー。`W` `A` `S` `D`、`J`（ジャンプ）、`N`（スニーク）、`R`（ダッシュ）
- `state`: `sneaking`、`sprinting`、`swimming`、`gliding`、`sleeping`、`on_ground` のうち、当てはまるもの
- `health`、`food`: 体力と満腹度。体力はハート半分を 1 とする

## recorder.json

記録の開始時と終了時、書き込みに失敗したとき、そのほか 30 秒ごとに更新する。

```json
{
  "schema": 1,
  "pluginVersion": "0.3.0",
  "serverId": null,
  "runId": "20261226-025859.418",
  "instance": "5c961c380ecb",
  "state": "closed",
  "startedAt": "2026-12-26T02:59:17.120+09:00",
  "updatedAt": "2026-12-26T03:10:20.518+09:00",
  "closedAt": "2026-12-26T03:10:20.518+09:00",
  "written": { "events": 266, "samples": 22, "tracks": 539 },
  "dropped": { "events": 0, "samples": 0, "tracks": 0 },
  "skippedSamples": 0,
  "skippedTracks": 0,
  "lastError": null
}
```

- `state`: `recording`（記録中か、強制終了した）、`closed`（最後まで書いて終わった）、`failed`（最後まで書けなかった）
- `written`: 各ファイルの行数。記録中は実際より少ないことがある
- `dropped`: 記録できなかった行の数。列があふれた、停止までに書けなかった、値を写し取れなかった、など
- `skippedSamples`、`skippedTracks`: 書き込みが間に合わず、定期的な記録を飛ばした回数
- `written`、`dropped`、`skippedSamples`、`skippedTracks` は、同じフォルダに書いた分の合計。`/reload` しても 0 に戻らない
- `lastError`: 最後に起きた失敗。回復しても消えない
