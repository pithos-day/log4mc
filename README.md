# log4mc

サーバーの出来事とプレイヤーの行動を、起動ごとのフォルダに JSONL で記録するプラグイン。Paper 26.4.1 で動く。
書き込みは専用のスレッドで行い、記録できなかった行があれば数を残す。集計や表示はしない。
詳しくは[ドキュメント](docs/README.md)を参照。

## インストール

[Releases](https://github.com/pithos-day/log4mc/releases) の `log4mc.jar` を、サーバーの `plugins/` に置く。

ソースからビルドするときは、JDK 25 以上と Maven を用意し、`JAVA_HOME` に JDK の場所を指定する。

```sh
git clone https://github.com/pithos-day/log4mc.git
cd log4mc
mvn package
cp target/log4mc.jar <サーバーのフォルダ>/plugins/
```

## 使い方

jar を置いてサーバーを起動すると、記録が始まる。止めるには、設定の `enabled` を `false` にする。

- `plugins/log4mc/config.json`: 設定。最初の起動で作られ、変更は次の起動から効く。詳しくは [docs/config.md](docs/config.md#設定ファイル)
- `plugins/log4mc/runs/<起動日時>/`: 記録。詳しくは [docs/output.md](docs/output.md#ファイル)
  - `events.jsonl`: 死亡、採掘、作成、爆発、延焼などの出来事と、サーバーの負荷
  - `samples.jsonl`: 10 秒ごとの位置、体力、満腹度、経験値、周りの明るさや時刻
  - `tracks.jsonl`: 0.2 秒ごとの動きと体力。変わったときだけ書く
  - `recorder.json`: 記録の状態と、欠けの有無

前回までの `.jsonl` は、起動時に `.jsonl.gz` へ圧縮する。古い記録は、設定しない限り消さない。詳しくは [docs/config.md](docs/config.md#古い記録の圧縮と削除)

チャットの本文、IP アドレス、スペクテイターの行動は、設定で有効にしない限り記録しない。

例:

```sh
# 死亡の記録だけを見る（圧縮したものも含む）
zgrep '"type":"death"' plugins/log4mc/runs/*/events.jsonl*

# ほかのツールから、設定と書き出し先を渡して起動する
java -Dlog4mc.config=/絶対パス/config.json -jar paper.jar

# Bot の行動を、記録に書き込む（サーバーのコンソールや RCON から）
log4mc activity Kai hunt
```

コマンドは [docs/config.md](docs/config.md#目印と行動を書き込む)、設定の渡し方は [docs/config.md](docs/config.md#ほかのツールから使う) を参照。

## 開発

```sh
mvn test    # サーバーなしで動く自動テスト

# リリース: pom.xml の version を上げてコミットし、同じ版のタグを push する
git tag v0.1.0 && git push origin main v0.1.0
```

## ライセンス

MIT
