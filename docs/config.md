# 設定

README の「使い方」の続き。

## 設定ファイル

`plugins/log4mc/config.json` に置く。なければ、サーバーの起動時に既定値で作る。

| 項目 | 既定値 | 内容 |
| --- | --- | --- |
| `schema` | `1` | 設定の形式の版。`1` 以外なら記録を始めない |
| `enabled` | `true` | `false` なら何も記録しない |
| `spectators` | `false` | `true` なら、スペクテイターの行動や動きも記録する（[スペクテイター](#スペクテイター)） |
| `outputDir` | 起動ごとのフォルダ | 書き出すフォルダの絶対パス。指定したフォルダは log4mc が作らないので、先に用意する |
| `serverId` | `null` | サーバーを見分けるための文字列。`recorder.json` にそのまま書く |
| `runId` | 起動ごとのフォルダの名前 | 起動回を見分けるための文字列。`recorder.json` にそのまま書く。`outputDir` を指定したときの既定値は `null` |
| `events.<種類>` | 下の表 | `false` にした種類は記録しない |
| `samples.intervalSec` | `10` | `samples.jsonl` の間隔（秒）。`0` なら書かない |
| `samples.fields` | `["position", "health", "food", "xp", "environment"]` | `samples.jsonl` に入れる項目。`inventory` も選べる |
| `tracks.intervalTicks` | `4` | `tracks.jsonl` の間隔（tick）。`0` なら書かない |
| `totals.intervalSec` | `60` | 累計を書く間隔（秒）。`0` なら、退出したときだけ書く |
| `load.intervalSec` | `10` | サーバーの負荷（`server_load`）を書く間隔（秒）。`0` なら書かない |
| `privacy.ip` | `false` | `true` なら、`session_start` に IP アドレスを書く |
| `storage.compress` | `true` | 前回までの記録を圧縮する |
| `storage.keepDays` | `0` | 最後に書いてからこの日数を過ぎた記録を消す。`0` なら消さない |
| `storage.maxTotalMb` | `0` | 記録の合計がこの大きさ（MB）を超えたら、古いものから消す。`0` なら消さない |

- 省略した項目と `null` は、既定値になる
- 知らない項目は無視し、まとめて1度だけ警告する
- JSON が壊れているときや、値の型が違うときは、記録を始めずに理由をログに出す。サーバーは普通に動く
- 間隔はサーバーの tick で数えるので、処理が遅れている間は実時間より長くなる

## 記録が分かれる単位

サーバーの起動から停止までの1回分を「起動回」と呼ぶ。`outputDir` を省略すると、起動回ごとに `plugins/log4mc/runs/<起動日時>/` を作る。`/reload` のときは、同じフォルダに続ける。

`outputDir` を指定すると、起動し直しても同じフォルダに追記する。

## 古い記録の圧縮と削除

起動時と1日ごとに、`plugins/log4mc/runs/` にある前回までの記録を整理する。記録とは別のスレッドで行い、サーバーの起動や停止を待たせない。

- `.jsonl` を `.jsonl.gz` に圧縮する。元に戻せることを確かめてから、元のファイルを消す。途中で停止したら、次の起動でやり直す
- `storage.keepDays` と `storage.maxTotalMb` のどちらかに当てはまった記録を消し、消したものをログに出す
- 記録の合計の大きさをログに出す。消す設定をしていなくて、5 GB を超えていれば警告する

次のものは、圧縮も削除もしない。

- 今の起動回の記録。合計の大きさには含める
- 名前を変えたフォルダ。残したい記録は、フォルダの名前を変えておけば消えない
- log4mc が作っていないファイル。フォルダに残っていれば、フォルダも消さない
- `outputDir` を指定したときや、ほかのツールから設定を渡されたときの記録

再起動しない間は、今の起動回の記録が圧縮されないまま増え続ける。

## ほかのツールから使う

サーバーを管理するツールなどが、起動のたびに設定を渡せる。Java の起動時に、設定ファイルの場所をシステムプロパティで指定する。

```sh
java -Dlog4mc.config=/絶対パス/config.json -jar paper.jar
```

- `plugins/log4mc/config.json` は読まず、作りもしない
- 書き出し先は渡す側が決める。`outputDir` がなければ、記録を始めずに理由をログに出す
- log4mc が書くのは、`outputDir` の中の `events.jsonl`、`samples.jsonl`、`tracks.jsonl`、`recorder.json` と、一時ファイルの `recorder.json.tmp` だけ。ほかのファイルを一緒に置いてよい
- 新しい項目を足した設定を古い log4mc に渡しても、知らない項目を無視して動く

[mcfleet](https://github.com/pithos-day/mcfleet) は、この方法で log4mc を使う。

## 出来事の切り替え

`chat` だけが既定で無効。ほかはすべて有効。

| 種類 | 記録される `type` |
| --- | --- |
| `session` | `session_start`、`session_end` |
| `container` | `container_open`、`container_change`、`container_close` |
| `mob_target` | `mob_target`、`mob_target_end` |
| `effect` | `effect`、`effect_end` |
| `death`、`kill`、`damage`、`attack`、`shoot` | 同じ名前 |
| `block_break`、`block_break_abort`、`block_place`、`interact` | 同じ名前 |
| `explosion`、`block_burn`、`entity_block_break` | 同じ名前 |
| `craft`、`enchant`、`anvil`、`grindstone`、`consume` | 同じ名前 |
| `item_pickup`、`item_drop`、`inventory_change` | 同じ名前 |
| `mark`、`activity` | 同じ名前。[コマンド](#目印と行動を書き込む)で書き込んだもの |
| `advancement`、`gamemode_change`、`teleport`、`world_change`、`respawn`、`chat` | 同じ名前 |

## スペクテイター

スペクテイターモードの間は、次のものだけを記録する。`spectators` を `true` にすると、ほかのプレイヤーと同じように記録する。

- `session_start`、`session_end`
- `gamemode_change`。記録が途切れた区間が分かる
- `death`、`chat`

ほかのプレイヤーの行の `nearby` にも、スペクテイターを入れない。

## 目印と行動を書き込む

Bot を動かすプログラムなどが、サーバーのコンソールや RCON から、記録に書き込める。ゲーム内では OP（権限 `log4mc.write`）だけが使える。

```
log4mc mark <プレイヤー> <ラベル> [JSON のオブジェクト]
log4mc activity <プレイヤー> <行動の名前>
log4mc activity <プレイヤー> -
```

- `mark`: 目印を1行書く。計画の失敗のように、記録から分からないことを残せる
- `activity`: 今している行動を知らせる。`-` で終わるまで、その人の `events.jsonl` と `samples.jsonl` の行に `activity` が付く
- ラベルと行動の名前は、空白を含まない 64 文字まで
- JSON の中でも、続いた空白は1つにまとまる。残すときは `\u0020` と書く
- 参加しているプレイヤーにだけ書き込める。行動は、退出すると終わる
- 書き込めなかったときの返答は `記録できません:` で始まる

例:

```
log4mc mark Kai plan_failed {"goal":"iron_pickaxe","reason":"鉄が見つからない"}
log4mc activity Kai hunt
```

## プライバシー

次のものは、設定にかかわらず記録しない。

- プレイヤーが打ったコマンド（`/log4mc` で書き込んだ内容は除く）
- 看板や本の文章、アイテムに付けた名前

ただし、死亡文（`death` の `message`）には、武器に付けた名前が入ることがある。
