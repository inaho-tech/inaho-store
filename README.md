# Inaho Store

inaho-tech の Android アプリを GitHub Releases から配布する個人用ストア。
端末は [静的カタログ](https://raw.githubusercontent.com/inaho-tech/inaho-store/main/catalog.json) を
1 回の GET で取得する。画像と APK は必要なときに個別に取得する。GitHub トークンは端末に配布しない。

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

以下は Step 2～4 で追加する Android 側の構成予定。

```text
settings.gradle.kts / build.gradle.kts / gradle/
app/
  build.gradle.kts
  src/main/
    AndroidManifest.xml
    res/
    java/io/github/inahotech/inahostore/
      data/          モデル、カタログ取得、ローカルキャッシュ、設定、PackageManager
      domain/        更新判定、バージョン比較、ABI 選択
      install/       APK 取得、検証、PackageInstaller、結果受信
      ui/            ViewModel、ホーム、更新、詳細、設定
        jelly/       Made of Jelly 共通アイコンと操作時の動き
        theme/       Material 3、Dynamic Color、ダークテーマ
      worker/        定期チェックと通知
  src/test/
  src/androidTest/
```

[Made of Jelly](https://github.com/minwookshin/madeofjelly) は Web 向けのため、
公式 SVG とアニメーション定義を基に Compose 用の共通部品を作り、
全画面のナビゲーション、主要操作、設定に使用する。素材の導入時に取得元のコミットと MIT ライセンスを同梱する。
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
