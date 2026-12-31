<p align="center"><img src="app/src/main/res/drawable-nodpi/store_bag.png" width="88" alt="Inaho Storeアプリアイコン"></p>
<h1 align="center">Inaho Store</h1>
<p align="center">
  <strong>アプリを探す、インストールする、まとめて更新する。</strong><br>
  Inaho TechのAndroidアプリを一か所で管理できるストアです。
</p>
<p align="center">日本語 · <a href="README.en.md">English</a></p>
<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin Compose">
</p>
<p align="center">
  <a href="https://github.com/inaho-tech/inaho-store/releases"><img src="https://img.shields.io/badge/Get%20it%20on-GitHub-181717?logo=github" alt="Get it on GitHub"></a>
</p>

## Inaho Storeについて

Inaho Storeは、Inaho Techが公開しているAndroidアプリを一か所で探して更新できるストアです。各アプリの詳細画面でスクリーンショットや変更内容を確認し、GitHub Releasesから端末に合うAPKをダウンロードできます。

## プライバシーを中心にした設計

ログインやGitHubトークンの設定は不要です。設定やカタログのキャッシュは端末内に保存し、インストール状況も端末内で照合します。広告やアクセス解析のためのトラッキングは行いません。カタログの更新、画像の表示、APKの取得にはGitHubなどの配信元と通信します。

## 主な機能

### アプリの検索とインストール

- アプリ名や説明での検索、導入状況による絞り込み、更新日や名前での並び替え
- スクリーンショットのスワイプ表示、リリースノートの閲覧、GitHubリンクのコピー
- 端末に合うAPKの自動選択、バックグラウンドでのダウンロード、SHA-256による整合性の確認

### 更新と通知

- 導入済みアプリの一括更新とInaho Store自身のアップデート
- アプリごとのベータ版の受け取り設定と過去のバージョンの選択
- 新着アプリと更新の通知。新着通知をタップすると、そのアプリの詳細画面が開きます。

## プロジェクト構成

```text
.
├── app/                 Androidアプリ（Kotlin / Jetpack Compose）
├── .github/workflows/   カタログの自動更新
├── apps.json            配布するアプリの登録情報
├── catalog.json         アプリが読み込む公開カタログ
├── schemas/             登録情報とカタログのJSON Schema
├── scripts/             カタログとアニメーションデータの生成
├── test/                カタログ生成のテスト
└── gradle/              Gradle Wrapper
```

## ビルド

Android Studio、JDK 17以上、Android SDK 37を用意します。

```powershell
.\gradlew.bat assembleDebug
```

APKは `app/build/outputs/apk/debug/app-debug.apk` に生成されます。

カタログへのアプリの追加、テスト、配布用ビルドの手順は [開発・運用ガイド](DEVELOPMENT.md) を参照してください。

## アップデート

初回は [GitHub Releases](https://github.com/inaho-tech/inaho-store/releases/latest) からInaho StoreのAPKをダウンロードします。ストアからアプリを導入する際は、Androidの設定で「この提供元のアプリを許可」をオンにしてください。

「更新」タブでアプリを個別に更新できます。「すべて更新」を選ぶと、対象を確認したあとに1件ずつ更新し、Inaho Store自身は最後に更新します。

設定で「新着アプリと更新を通知」をオンにすると、起動時と約6時間ごとの定期チェックで新着や更新をお知らせします。すぐに確認したい場合はホーム右上の再読み込みボタンを押してください。新しいリリースはGitHub Actionsがカタログを更新したあとに表示されます。

## 免責事項

インストールには Android の許可が必要です。ベータ版は動作が不安定な場合があります。旧版への変更にはアンインストールが必要な場合があり、端末内のデータが失われることがあります。

更新時の確認画面の有無は Android が決定します。一括更新を承認した場合も、アプリごとに Android の確認が必要になることがあります。強制停止や OS の実行制限でバックグラウンド処理が中断する場合があります。

更新通知には端末の通知権限が必要です。定期チェックの時刻は通信状況や端末の省電力設定によって変わります。オフラインで表示される一覧は最新の配布状況と異なる場合があります。

不具合の報告やお問い合わせは [GitHub Issues](https://github.com/inaho-tech/inaho-store/issues) までお願いします。

## ライセンス

Inaho Store本体のライセンスはこのリポジトリに明記されていません。[Made of Jelly](https://github.com/minwookshin/madeofjelly) の [MITライセンス](app/src/main/res/raw/madeofjelly_license.txt) など、第三者コンポーネントのライセンスはアプリ内の設定から確認できます。公開APKに対応するソースは、各リリースのタグを参照してください。

## 作者

[Inaho Tech](https://github.com/inaho-tech)
