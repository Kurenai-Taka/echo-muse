# Echo Muse が利用する Gadget SDK の範囲

Meta の `muse-gadget-sdk` に対する仕様追随、公式テストベクター・Python 実装との相互運用検証、および `libmuse_opus.so` / `libmuse_wakeword.so` のビルドは [`nuitsjp/muse-gadget-android`](https://github.com/nuitsjp/muse-gadget-android) リポジトリ側で行う。
`echo-muse` は `settings.gradle.kts` で `com.github.nuitsjp.muse-gadget-android` グループに限定した JitPack リポジトリを宣言し、`app/build.gradle.kts` から `media-rtc`（`core` を推移的に含む）と `wakeword` のバージョンを指定して取り込む。

## 対象

- 通信・認証（Noise XX、Protobuf、BLE Community Pairing v5、VM 選択、Device API、Link、クラッシュレポート送信）、音声・映像通話（24kHz PCM・Opus・ICE-lite STUN・SRTP/SRTCP・MediaCodec H.264 デコード）、アバター同期、効果音再生（`sound.play`）、ウェイクワード推論は `muse-gadget-android` の公開 API を利用する。
- チャット本文の抽出、汎用的な端末の遠隔操作、Wi-Fi 設定、他機種のファームウェアは対象外。Echo Muse は `echomuse.health`（利用中の `muse-gadget-android` タグを返す `sdk_version` を含む）、`display.card`、`sound.play`、`device.guide` を公開する（`device.*` は SDK 予約接頭辞のため `device.health` は `echomuse.health` に改名した）。
- `SavedPairing` は `pairing_id` フィールドを必須とする。`pairing_id` を持たない旧形式の `pairing.json` は読み込まれないため、更新後は再ペアリングが必要。

## 効果音・通知音の再生（`sound.play`）

`muse-gadget-android` の `AndroidSoundPlayer` と `LinkSession.soundPlayCommand` により、`sound.play` コマンドを公開する。

- Muse の VM 上にある MP3 ファイルを `/fs/raw/` 経由で取得して再生する（最大 512 KiB、最長 30 秒）。
- 同時再生は 1 件のみで、再生中の重複要求は `busy` を返す。音声通話開始・制御接続終了・アンペアリング・サービス終了時に `AndroidSoundPlayer.close()` で再生を停止してリソースを解放する。

## 通信時の制約

以下の制約は `muse-gadget-android` の `MuseTrustManager`、`MuseApi`、`GadgetStateStore`（`refresh` / `wake`）側で実装されている。

- Android が検証した経路の証明書と公開鍵を SHA-256 で照合し、侵害済みのルートを拒否する。公式 PEM の廃止済みルートだけでは追加拒否しない。
- API および WebSocket（`/v1/noise`）のトークン付きリクエストは同一オリジン内のリダイレクトのみ最大5回追跡し、更新用 POST は 307 と 308 のみに限定し、転送時に Proxy-Authorization を除く。更新は直列化し、保存済みトークンを再確認する。更新記録の保存に失敗した場合はリクエストを送信しない。リクエストヘッダーの送信開始前に失敗した場合はすぐ再試行できる。送信開始後の応答未達、応答の解析失敗、更新後の保存失敗、503 を除く 5xx では同じトークンをプロセス内で300秒間再送しない。未送信や503では今回作成した更新記録だけを消す。更新 API が401を返した場合は、更新開始時と同じペアリングだけを解除し、再ペアリングを促す。
- VM 起動は同じペアリングの全経路で30秒以上空ける。再ペアリング時は最低間隔と VM ごとの待機時間をリセットする。401、403、404 は VM ごとに600秒抑止する。429 と 503 は Retry-After を30〜3600秒に制限し、指定がなければ60秒から倍増する。待機時間に最大25%のジッターを加える。上流 Python と異なり Retry-After のない 503 も指数バックオフの対象とする。
