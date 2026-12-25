# log4mc

サーバーの出来事とプレイヤーの行動を、起動回ごとのフォルダに JSONL で記録するプラグイン。Paper 26.4.1 で動く。
記録だけを行い、集計や表示は [mcfleet](https://github.com/pithos-day/mcfleet) に任せる。書き込みは専用のスレッドで行い、記録できなかった行があれば数を残す。
詳しくは[ドキュメント](docs/README.md)を参照。

## インストール

必要なもの: JDK 25 以上、Maven。

`JAVA_HOME` に JDK 25 以上を指定してビルドし、できた jar をサーバーの `plugins/` に置く。

```sh
git clone https://github.com/pithos-day/log4mc.git
cd log4mc
mvn package
cp target/log4mc.jar <サーバーのフォルダ>/plugins/
```

## 使い方

```sh
java -Dlog4mc.config=/絶対パス/recorder-config.json -jar paper.jar
```

- `-Dlog4mc.config` を付けなければ、何も記録しない

設定ファイルに必要な項目は `outputDir` だけ。詳しくは [docs/config.md](docs/config.md#設定ファイル)

```json
{
  "schema": 1,
  "outputDir": "/絶対パス/runs/1"
}
```

`outputDir` には、先に作っておいたフォルダを指定する。次の4つのファイルができる。詳しくは [docs/output.md](docs/output.md#ファイル)

- `events.jsonl`: 死亡、採掘、作成などの出来事
- `samples.jsonl`: 10 秒ごとの位置、体力、満腹度、経験値
- `tracks.jsonl`: 0.2 秒ごとの動き。変わったときだけ書く
- `recorder.json`: 記録の状態と、欠けの有無

## 開発

```sh
mvn test    # サーバーなしで動く自動テスト
```

## ライセンス

MIT
