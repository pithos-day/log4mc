# 設定

README の「使い方」の続き。

## 設定ファイル

| 項目 | 既定値 | 内容 |
| --- | --- | --- |
| `schema` | `1` | 設定の形式の版。`1` 以外なら記録を始めない |
| `outputDir` | （必須） | 書き出すフォルダの絶対パス。log4mc はフォルダを作らない |
| `serverId`、`runId` | `null` | `recorder.json` にそのまま書く |
| `events.<種類>` | 下の表 | `false` にした種類は記録しない |
| `samples.intervalSec` | `10` | `samples.jsonl` の間隔（秒）。`0` なら書かない |
| `samples.fields` | `["position", "health", "food", "xp"]` | `samples.jsonl` に入れる項目。`inventory` も選べる |
| `tracks.intervalTicks` | `4` | `tracks.jsonl` の間隔（tick）。`0` なら書かない |
| `totals.intervalSec` | `60` | 累計を書く間隔（秒）。`0` なら、退出したときだけ書く |
| `privacy.ip` | `false` | `true` なら、`session_start` に IP アドレスを書く |

- 省略した項目と `null` は、既定値になる
- 知らない項目は無視し、まとめて1度だけ警告する
- JSON が壊れているときや、値の型が違うときは、記録を始めずに理由をログに出す。サーバーは普通に動く
- 間隔はサーバーの tick で数えるので、処理が遅れている間は実時間より長くなる

## 出来事の切り替え

`chat` だけが既定で無効。ほかはすべて有効。

| 種類 | 記録される `type` |
| --- | --- |
| `session` | `session_start`、`session_end` |
| `container` | `container_open`、`container_change`、`container_close` |
| `death`、`kill`、`damage`、`attack`、`shoot` | 同じ名前 |
| `block_break`、`block_place`、`interact` | 同じ名前 |
| `craft`、`enchant`、`anvil`、`grindstone`、`consume` | 同じ名前 |
| `item_pickup`、`item_drop`、`inventory_change` | 同じ名前 |
| `advancement`、`world_change`、`respawn`、`chat` | 同じ名前 |

## プライバシー

次のものは、設定にかかわらず記録しない。

- プレイヤーが打ったコマンド
- 看板や本の文章、アイテムに付けた名前

ただし、死亡文（`death` の `message`）には、武器に付けた名前が入ることがある。
