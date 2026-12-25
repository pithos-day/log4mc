# 出力の形式

README の「使い方」の続き。実機で取った記録が [examples](examples/) にある。

## ファイル

| ファイル | 内容 |
| --- | --- |
| `events.jsonl` | 出来事。起きるたびに1行 |
| `samples.jsonl` | 定期的に取った状態。プレイヤーごとに1行 |
| `tracks.jsonl` | 細かい間隔で取った動き。変わったときだけ1行 |
| `recorder.json` | 記録の状態と、欠けの有無 |

JSONL は UTF-8 で、既にある行は書き換えない。同じフォルダで起動し直したときや `/reload` のときは、続きに追記する。強制終了で行の途中までしか書けていなければ、その断片を取り除き、`dropped` に数えてから続ける。

## 共通の項目

```json
{"v":1,"instance":"5c961c380ecb","seq":42,"at":"2026-12-26T02:32:40.120+09:00","tick":431,"type":"block_break","player":{"uuid":"a3ed28af-f8c4-3716-8747-f0cacbac5ba1","name":"Kai"},"session":"7c0e12ab34cd","gamemode":"survival","pos":{"world":"minecraft:overworld","x":0.5,"y":64.0,"z":0.5},"block":{"type":"minecraft:stone","x":1,"y":63,"z":0},"tool":"minecraft:iron_pickaxe"}
```

| 項目 | 内容 |
| --- | --- |
| `v` | 形式の版 |
| `instance` | プラグインが有効になるたびに変わる ID |
| `seq` | `instance` の中で、ファイルごとに 1 から増える番号。捨てた行の番号は飛ぶ |
| `at`、`tick` | 起きた時刻。クリックの結果を待ってから書く行があるので、`seq` の順と前後することがある |
| `type` | 行の種類 |
| `player`、`session`、`gamemode`、`pos` | 誰が、どのセッションで、どこにいたか。`tracks.jsonl` は `session` と `pos` だけ |

ブロックやアイテムなどの種類は `minecraft:stone` のようなキーで書く。分からない値は `null` にする。

## 出来事ごとの例

共通の項目を除いて示す。

```json
{"type":"session_start","firstJoin":true,"alreadyOnline":false}
{"type":"session_end","reason":"disconnected","totals":{"playTicks":2343,"distanceCm":{"walk":3806,"sprint":18433},"damageDealt":11.0,"damageTaken":0.0,"mobKills":0,"playerKills":1,"deaths":1}}
{"type":"totals","totals":{"playTicks":164,"distanceCm":{"walk":63,"sprint":0},"damageDealt":0.0,"damageTaken":0.0,"mobKills":0,"playerKills":0,"deaths":0}}
{"type":"death","damageType":"minecraft:arrow","messageKey":"death.attack.arrow","message":"Kai was shot by Skeleton","killer":{"type":"minecraft:skeleton"},"direct":"minecraft:arrow","weapon":"minecraft:bow","keptInventory":false,"nearby":[{"type":"minecraft:skeleton","x":31.061,"y":-59.035,"z":1.51,"health":15.41}]}
{"type":"kill","victim":{"type":"minecraft:cow"},"weapon":"minecraft:bow","damageType":"minecraft:arrow","byPlayer":true}
{"type":"damage","amount":1.0,"damageType":"minecraft:on_fire","attacker":null,"direct":null,"health":6.17,"nearby":[]}
{"type":"attack","victim":{"type":"minecraft:pig"},"amount":1.0,"damageType":"minecraft:player_attack","weapon":null}
{"type":"shoot","projectile":"minecraft:snowball","weapon":"minecraft:snowball"}
{"type":"block_break","block":{"type":"minecraft:spruce_log","x":2,"y":76,"z":8},"tool":null}
{"type":"block_place","block":{"type":"minecraft:crafting_table","x":1,"y":72,"z":8}}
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
{"type":"world_change","from":"minecraft:overworld","to":"minecraft:the_nether"}
{"type":"respawn","reason":"death"}
{"type":"chat","message":"こんにちは"}
```

- `session_end` の `reason`: `disconnected`、`kicked`、`timed_out`、`erroneous_state`、`server_stop`（停止）、`plugin_disable`（`/reload` など）
- `alreadyOnline`: 記録を始めたときに、既に参加していたか。そのときの `firstJoin` は `null`
- `totals`: セッションの開始からの累計。`distanceCm` は、サーバーの統計にある移動手段がすべて入る。ダメージはハート半分を 1 とする。途中で統計を減らされた項目は、その後 `null` になる
- `nearby`: 周囲 16 ブロックの生き物を、近い順に 16 体まで
- `damage` の `health`: ダメージを受ける前の体力
- `container_change` の `delta`: 入れたら正、出したら負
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
{"type":"sample","pos":{"world":"minecraft:overworld","x":2.5,"y":-60.0,"z":7.5,"yaw":0.0,"pitch":0.0},"health":20.0,"maxHealth":20.0,"food":20,"saturation":5.0,"xpLevel":0,"xpProgress":0.0}
```

## tracks.jsonl

```json
{"v":1,"instance":"5c961c380ecb","seq":3,"at":"2026-12-26T02:32:17.804+09:00","tick":307,"type":"track","session":"7c0e12ab34cd","pos":{"world":"minecraft:overworld","x":-0.5,"y":-60.0,"z":-0.5,"yaw":90.0,"pitch":0.0},"input":"WR","state":["sprinting","on_ground"],"held":"minecraft:stone_sword","vehicle":null}
```

- 行がない間は、前の行の状態が続いている
- `input`: 押しているキー。`W` `A` `S` `D`、`J`（ジャンプ）、`N`（スニーク）、`R`（ダッシュ）
- `state`: `sneaking`、`sprinting`、`swimming`、`gliding`、`sleeping`、`on_ground` のうち、当てはまるもの

## recorder.json

- `state`: `recording`（記録中か、強制終了した）、`closed`（最後まで書いて終わった）、`failed`（最後まで書けなかった）
- `written`: 各ファイルの行数。30 秒ごとに更新するので、記録中は実際より少ないことがある
- `dropped`: 記録できなかった行の数。列があふれた、停止までに書けなかった、値を写し取れなかった、など
- `skippedSamples`、`skippedTracks`: 書き込みが間に合わず、定期的な記録を飛ばした回数
- `lastError`: 最後に起きた失敗。回復しても消えない
