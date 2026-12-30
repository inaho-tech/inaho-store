# Inaho Store

inaho-tech の Android アプリを GitHub Releases から配布する個人用ストア。
端末は [静的カタログ](https://raw.githubusercontent.com/inaho-tech/inaho-store/main/catalog.json) を
公開時は 1 回の GET で取得する。画像と APK は必要なときに個別に取得する。APK に GitHub トークンは含めない。

## Android 版

Android 8.0 以降に対応。ホームのアプリ行をタップすると詳細、右のボタンでインストール・更新・起動を行える。
初回は「この提供元のアプリを許可」の設定から戻ると取得を続行する。Android 12 以降では
ストア経由で導入したアプリとストア自身の更新で確認の省略を要求する。実際の確認の要否は OS が決定する。
設定で更新通知をオンにすると、ネットワーク接続時に約 6 時間ごとに確認する。ベータ版は各詳細画面で選択する。

初回起動時のオフライン対策としてビルド時の catalog.json を同梱する。通信エラー時は最後に取得した一覧を優先する。
ストアのリポジトリが非公開の場合でも、同梱一覧にある公開 APK は取得できる。
非公開期間に最新の一覧やストアの APK が必要な場合のみ、設定の「非公開リポジトリに接続」から、
対象を inaho-tech/inaho-store に限定した Contents 読み取り専用の fine-grained personal access token を登録できる。
トークンは Android Keystore の鍵で暗号化する。公開 URL が 404 を返した場合に GitHub Contents API を使い、
登録中はストア自身の APK を assetId で GitHub Releases API から取得する。公開後は設定から接続情報を削除できる。
GitHub Actions の GITHUB_TOKEN と個人のトークンは別物で、どちらもソースや配布 APK に書き込まない。

Android SDK 37 と JDK 17 以上を用意し、Windows では次のコマンドで検証する。

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleRelease
```

署名はローカルの .local/inaho.jks（別名 inaho）と .local/signing.txt を使う。
この 2 ファイルは非公開で保管し、同じ署名を継続使用する。未設定の場合、リリースビルドは未署名になる。
更新時は versionCode と versionName を上げ、署名済み APK を InahoStore-<version>.apk として
対応する v<version> タグの GitHub Release に添付する。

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
      PrivateAccess.kt 非公開リポジトリの任意設定
      Installer.kt     APK 取得、検証、PackageInstaller、結果受信
      MainActivity.kt  権限、テーマ、画面遷移
      StoreUi.kt       ホーム、更新、Made of Jelly 共通部品
      Details.kt       詳細、設定、リリース履歴
      Updates.kt       ViewModel、定期チェックと通知
  src/test/
```

[Made of Jelly](https://github.com/minwookshin/madeofjelly) は Web 向けのため、
公式 SVG に Compose の動きを付け、ナビゲーション、主要操作、設定に使用する。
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
- 他のリポジトリから即時更新する場合は、ストアへの書き込み権限を持つトークンで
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
| iconUrl / screenshots | HTTPS の画像。未設定時は null と空配列 |
| allowPrerelease | ベータ版をカタログに含める許可。端末での受け取りはアプリ別のオプトイン |
| apkPatterns | 大文字小文字を区別しない正規表現の優先順。最初に一致したグループ内の APK を採用 |
| abiPattern | 名前付きグループ abi で ABI を抽出。表記なしは universal とみなす |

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
