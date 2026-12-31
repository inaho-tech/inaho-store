# Inaho Store 開発・運用ガイド

[READMEに戻る](README.md)

Inaho Tech の Android アプリを GitHub Releases から配布する個人用ストア。
端末は [静的カタログ](https://raw.githubusercontent.com/inaho-tech/inaho-store/main/catalog.json) を
通常は 1 回の GET で取得する。手動再読み込み時とその後 5 分以内の自動確認では、先に GitHub の公開 Atom フィードで
catalog.json の最新コミットを確認し、そのコミットを指定して静的 JSON を取得する。ブランチのキャッシュを避けるため計 2 回の GET を行う。
GitHub Actions がカタログを更新する前のリリースは表示できない。通信や検証に失敗した場合は保存済みの一覧を残す。
画像と APK は必要なときに個別に取得する。APK に GitHub トークンは含めない。

## Android 版

Android 8.0 以降に対応。ホームのアプリ行をタップすると詳細、右のボタンでインストール・更新・起動を行える。
初回の案内は「ストアを開く」を押すまで表示する。機能説明の次にインストールと通知の許可を個別に選べる。
権限が不足しているときは影響を説明してから、設定に戻るか後回しにするかを選べる。案内から設定画面へ移動しても APK は取得しない。
アプリを選択してから「この提供元のアプリを許可」の設定へ移動した場合は、戻ると取得を続行する。Android 12 以降では
ストア経由で導入したアプリとストア自身の更新で確認の省略を要求する。実際の確認の要否は OS が決定する。
設定で「新着アプリと更新を通知」をオンにすると、起動時とネットワーク接続時の約 6 時間ごとの自動チェックで、導入済みアプリの更新をまとめて通知する。
新着は端末に対応する安定版がある未導入アプリを対象とし、手動再読み込みでも確認する。初回取得時は一覧を記録し、以降は新たに見つかった applicationId ごとに一度だけ通知する。
通知を消しても更新が残っていれば次の定期チェックで再通知する。ベータ版は各詳細画面で選択する。
ストア自身の更新後は、インストール済みの版を照合して完了済みの確認と一時 APK を削除する。

インストールを開始すると、データ同期用のフォアグラウンドサービスが APK の取得と検証を行う。
ホームに戻ったり他のアプリを開いたりしても継続する。ダウンロード中は通知からキャンセルできる。
検証後にストア内で確認し、承認後に再検証して Android の PackageInstaller に引き継ぐ。
バックグラウンドでは通知から確認できる。保留や Android の確認画面でのキャンセル後は、対象行から再開できる。
一度に保管する APK は 1 件。別のアプリを取得するには確認画面で保留中の APK を削除する。

更新タブの「すべて更新」は、導入済みで端末に対応する更新を一覧の順に処理し、ストア自身を最後に回す。
最初の APK の検証後、対象とバージョンをまとめて確認する。承認した版に限り 1 件ずつ取得・検証して更新する。
Android の確認が必要な場合はその都度操作する。「残りを中止」は処理中の 1 件を残して待機分を取り消す。
キャンセルやエラーが発生した場合は一括更新を停止する。バックグラウンドで次の取得を始められない場合はストアを開くと再開する。
強制停止や OS の実行制限で中断する場合がある。通知の許可と定期更新の設定は別々に変更できる。

設定から開発者の [GitHub](https://github.com/inaho-tech) と [X](https://x.com/inaho_tech)、
[ストアのソースコード](https://github.com/inaho-tech/inaho-store)、主要ライブラリのライセンスを参照できる。
[開発者ロゴ](https://avatars.githubusercontent.com/u/318154949?v=4) とライセンス本文はアプリに同梱している。

初回起動時のオフライン対策としてビルド時の catalog.json を同梱する。通信エラー時は最後に取得した一覧を優先する。
公開カタログと APK は匿名で取得する。アプリにログインやトークンの設定は不要。
画面は黒を基調とし、システムの壁紙やライトモード設定に影響されない。

Android SDK 37 と JDK 17 以上を用意し、Windows では次のコマンドで検証する。

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleRelease
```

署名はローカルの .local/inaho.jks（別名 inaho）と .local/signing.txt を使う。
この 2 ファイルは非公開で保管し、同じ署名を継続使用する。未設定の場合、リリースビルドは未署名になる。
ローカルビルドや実機へのインストールでは GitHub Release を作成しない。リリースは明示的な指示がある場合のみ行う。

## 構成

```text
.github/workflows/update-catalog.yml   更新と公開
apps.json                              手動管理するアプリ一覧
catalog.json                           Android が読む生成物
schemas/
  apps.schema.json                     入力の JSON Schema 2020-12
  catalog.schema.json                  出力の JSON Schema 2020-12
scripts/
  catalog.mjs                          API、選別、SHA-256、スキーマ検証
  update-catalog.mjs                   生成とファイル置換
test/catalog.test.mjs                  通信を伴わない自動テスト
package.json / package-lock.json       Node.js 依存関係
```

Android 側の構成

```text
settings.gradle.kts / gradle.properties / gradle/
app/
  build.gradle.kts
  src/main/
    AndroidManifest.xml
    res/
    java/io/github/inahotech/inahostore/
      Catalog.kt       モデル、バージョン比較、ABI 選択
      Repository.kt    取得、キャッシュ、PackageManager
      Welcome.kt       初回の機能説明と権限設定
      JellyControls.kt Magnetic Dock と Liquid Tabs の Compose 実装
      Motion.kt        固定の黒テーマ、等比アニメーション、更新ボタン
      About.kt         起動画面、権限、開発者情報、ライセンス、空の一覧
      InstallService.kt バックグラウンド処理と進捗通知
      Installer.kt     APK 取得、検証、PackageInstaller、結果受信
      MainActivity.kt  権限、テーマ、画面遷移
      StoreUi.kt       ホーム、更新、Made of Jelly 共通部品
      Details.kt       詳細、設定、リリース履歴
      Updates.kt       ViewModel、定期チェックと通知
  src/test/
```

[Made of Jelly](https://github.com/minwookshin/madeofjelly) は Web 向けのため、
公式アイコンの動きを 60 fps のベクターデータに変換し、JellyFrames.kt で再生する。
再生成には下記コミットの信頼できるソースを用い、プロジェクト直下で
`node scripts/jelly-frames.mjs path/to/madeofjelly` を実行する。生成済みのデータは app/src/main/assets/jelly に同梱する。
[Sort](https://madeofjelly.com/icons/sort) は並び替え、[Context Meter](https://madeofjelly.com/components/context-meter) を基にした円形表示はダウンロード進捗に使う。
[Magnetic Dock](https://madeofjelly.com/components/magnetic-dock) は下部ナビゲーションに、
[Liquid Tabs](https://madeofjelly.com/components/liquid-tabs) は一覧の絞り込みに使用する。
公式の source/ui/MagneticDock.tsx と source/ui/LiquidTabs.tsx を基に Kotlin に移植した。
どちらもタップのほかに左右のドラッグで選択できる。
取得元は f81314dfde07b65a9c0069825c710d0f55dbd690。MIT ライセンスは app/src/main/res/raw/madeofjelly_license.txt に同梱する。
端末のアニメーション無効設定に対応し、静止時も状態がわかるようにする。

## カタログの更新

Node.js 24 でリポジトリ直下から実行する。

```sh
npm ci --ignore-scripts
npm test
npm run catalog
```

ローカルでは公開 API を匿名で利用できる。環境変数 GITHUB_TOKEN がある場合は API 取得時に使用する。
Actions では標準トークンを使用する。対象は公開リポジトリと公開アセット。
既定ブランチへの Actions の書き込みが許可されていることが公開の前提になる。

- 毎時 17 分（UTC）、Actions の Run workflow、repository_dispatch の update-catalog で実行する。
- 設定やスクリプトの変更を既定ブランチへ push したときと、ストア自身の Release 公開時にも実行する。
- 連携済みの各アプリでは Release 公開時に `notify-inaho-store.yml` が APK のアップロードを最大 5 分待ち、ストアの `update-catalog.yml` を workflow_dispatch で起動する。
  新規連携にはストアの Actions 書き込み権限を持つトークンを各アプリの Actions Secrets に `INAHO_STORE_DISPATCH_TOKEN` として設定する。
- 別途 repository_dispatch を使う場合は、ストアへの書き込み権限を持つトークンで
  POST https://api.github.com/repos/inaho-tech/inaho-store/dispatches に
  `{"event_type":"update-catalog"}` を送る。定期更新のみなら追加のシークレットは不要。
- 生成・検証がすべて成功した場合に catalog.json を置き換える。API 障害や 404 は処理を失敗させ、直前の公開内容を保持する。
  リリース一覧が正常に空の場合は登録を維持する。生成時刻は含めず、差分がある場合だけコミットする。

## データ契約 v1

入力と出力のルートは schemaVersion と apps。必須フィールドと型は schemas 配下で定義する。
実データの例は [apps.json](apps.json) と [catalog.json](catalog.json) を参照。

| 入力 | 意味 |
| --- | --- |
| repository / applicationId | GitHub の所有者とリポジトリ名、Android の照合キー。各々一意 |
| name / summary | 表示名と説明 |
| shortSummary | 一覧用の短い説明。改行なしで36文字以内 |
| features | 詳細画面と検索で使う機能一覧。複数行の項目は先頭行が見出し、以降は1行につき1機能 |
| disclaimer | 免責事項・利用上の注意の全文。段落とリンクを保持する Markdown |
| iconUrl / screenshots | HTTPS の画像。未設定時は null と空配列 |
| allowPrerelease | ベータ版をカタログに含める許可。端末での受け取りはアプリ別のオプトイン |
| apkPatterns | 大文字小文字を区別しない正規表現の優先順。最初に一致したグループ内の APK を採用 |
| abiPattern | 名前付きグループ abi で ABI を抽出。表記なしは universal とみなす |

説明の更新時は、各アプリの日本語 README（Veiload は README.ja.md）の免責事項・注意事項・利用にあたってを省略せずに転記する。
PipiBox はアプリ内の WelcomeScreen.kt にある免責事項の全項目も含める。Inaho Store は自身の設定・動作上の注意を記載する。

ABI 分割時は arm64-v8a 等の正式名をファイル名に含める。各 APK は単独でインストール可能なものを配布する。
同じ ABI が重複すると生成を中止する。ストア自身の推奨名は InahoStore-1.0.0.apk。
PipiBox は現行名を優先し、旧名 PixBox のみのリリースにも対応する。

出力では正規表現を除いたアプリ情報に latestStableTag、latestPrereleaseTag、releases を加える。
該当版がないタグは null。下書きと対象 APK がない版を除き、公開日時の新しい順に安定版・プレリリース各 5 件まで収録する。

| リリースの項目 | 意味 |
| --- | --- |
| tag / versionName | Git タグと、数字の前の v を外した比較用バージョン名。例は v1.2.3 と 1.2.3 |
| publishedAt / prerelease | 公開日時と GitHub のプレリリース区分 |
| notesMarkdown | Release 本文。未記入時は空文字列 |
| apks | name、abi、url、sizeBytes、sha256 を持つファイル一覧 |

SHA-256 は GitHub のアセット digest を優先し、未提供時はダウンロードしながらサイズを確認して計算する。
ハッシュは配布ファイルの整合性確認用。Android 側でもインストール前にパッケージ名や署名の整合性を確認する。
versionName はタグ由来なので、公開時に Gradle の versionName と揃える。
過去版の選択は Android のダウングレード制約に従う。自動アンインストールは行わない。
