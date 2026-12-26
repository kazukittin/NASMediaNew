# NAS Media New

小澤さんのNAS（Synology DS223j、サーバー名 PoNChi）の中身をスマホから閲覧する
新規Androidアプリ。第1弾は **マンガ＋音声のみ**。

- パッケージ: `com.ponchi.nasmedianew`（旧 NASMediaApp と並べて試せる別パッケージ）
- アプリ名: NAS Media New
- 対象: Android 8.0（API 26）以上 / 自宅LAN内・SMB接続のみ（サーバー側コンポーネントなし）

設計の経緯・決定事項は `~/workspace/projects/nasmedia-new/brief.md`、
流用した仕様は `~/workspace/projects/nasmedia-v2/brief.md` / `design.md` を参照。
旧プロジェクト（kazukittin/NASMediaApp の v2ブランチ）は参照用に残してあり、
本プロジェクトはコードを丸ごとコピーせず、必要な実装だけを移植・分割した。

## 技術構成（詰まり対策）

- Kotlin + Jetpack Compose + Material 3、Navigation Compose
- SMBj 0.14.0、Media3 1.10.1
- バージョンは参照プロジェクトの実績値を使用:
  AGP 9.2.1 / Kotlin 2.3.10 / Compose BOM 2026.02.01 / Gradle 9.4.1（wrapper同梱）
- **Room / KSP は入れない**。進捗・設定は DataStore Preferences に JSON文字列で保存
- 認証情報は Android Keystore で暗号化して保存（保存済みなら自動入力＋自動接続）
- 1ファイル400行目安で機能ごとに分割（モノリス禁止）

## パッケージ構成

```
com.ponchi.nasmedianew
├─ MainActivity.kt          … 音量キーの受け渡し＋setContent
├─ NasApp.kt                … NavHost（Connect→Home→Manga/Reader・Audio/Player）、下部ナビ
├─ data/smb/                … SmbConnection / SmbModels / MangaRepository / AudioRepository / SmbDataSource
├─ data/settings/           … SecureNasCredentials（Keystore）/ ProgressStore（DataStore+JSON）
├─ playback/                … AudioPlaybackService（MediaSession・バックグラウンド再生）
├─ feature/connect/         … 接続画面（エラー原因別表示）
├─ feature/home/            … ホーム（マンガ/音声入口・接続先・切断・キャッシュ容量）
├─ feature/manga/           … ZIP一覧（DL進捗）/ ZIPリーダー（左開き）
├─ feature/audio/           … フォルダブラウズ / 再生画面
└─ ui/components, ui/theme  … 共通UI（状態表示・時刻整形）/ テーマ
```

## 第1弾で実装済み

### 土台・接続
- SMB接続（Manga / Voice 共有）、接続テストは Manga 共有の一覧取得で判定
- Keystore暗号化保存＋保存済みなら自動入力・自動接続試行
- エラー原因別表示（到達不可／認証失敗／共有なし）＋再試行

### マンガ
- Manga共有のZIP一覧（検索なし、キャッシュ済みバッジつき）
- タップでダウンロード（進捗％表示・キャンセル可、キャッシュは更新日時＋サイズで判定）
- ZIPリーダー: 左開き、右タップ＝次／左タップ＝前、スワイプ送り、中央タップでUI切替、
  ページスライダー（反転表示）、音量キー送り、終了位置を DataStore に保存して続きから開く

### 音声
- Voice共有のフォルダ階層ブラウズ（単一フォルダ階層は自動で潜る）
- ファイルタップで連続再生（作品フォルダ配下は複数フォルダを通し再生。MediaSession バックグラウンド再生・通知/ロック画面操作）
- ±15秒、次/前、シーク、トラック一覧からのジャンプ
- 再生速度 0.75〜2.0（フォルダ別に保存）
- スリープタイマー 10/20/30/60分（終了30秒前からフェードアウト）
- 再生位置を定期保存し、同じフォルダ・同じトラックを開き直すと続きから再開

## 未実装 / TODO

- DLsite絞り込みは実装済み（ジャンル／サークル／声優・作者／発売年、ジャンルはAND/OR切替、DLsite風チェックボックスUI）
- お気に入り、ホームの「続きから」棚（進捗保存だけは実装済み）
- マンガのキャッシュ個別削除（容量表示のみ実装）
- 音声のしおり、フォルダ最後で停止するスリープタイマー
- ビデオ（第2弾）、写真（第3弾）
- バックアップ／復元、アプリロック
- ミニプレイヤー常駐（再生画面への導線は下部ナビ経由のみ）

## ビルド確認手順（重要）

**このプロジェクトを作成したVMには Java / Android SDK がないため、ビルド確認は未実施。**
依存とAPIの整合性は参照プロジェクト（v2ブランチ）の実績構成に合わせて確認してあるが、
初回ビルドは以下で必ず確認すること:

1. Android Studio で `~/workspace/projects/NASMediaNew/` を開く
   （PCへ持っていく場合はフォルダごとコピーする。`gradlew` は同梱済み）
   ※ GitHub版にはバイナリの `gradle/wrapper/gradle-wrapper.jar` が含まれていない。
   Android Studio で開けば wrapper は自動で用意される。コマンドラインで使う場合は
   ローカル版フォルダから jar をコピーするか、`gradle wrapper --gradle-version 9.4.1` で再生成すること
   ※ ランチャーアイコンは minSdk 26 前提でアダプティブアイコン（mipmap-anydpi）のみ。
   旧来の mipmap-*/ic_launcher.webp は同梱していない
2. Gradle Sync を実行し、エラーが出たらメッセージをそのまま控える
3. `Build > Build App Bundle(s) / APK(s) > Build APK(s)` でビルド
4. 実機（Android 8.0以上）にインストールし、同一LANから NAS へ接続して
   マンガZIPのダウンロード→リーダー、音声フォルダの再生を確認する

### ビルド時に注意すべき点

- AGP 9.2.1 + Kotlin 2.3.10 の組み合わせは参照プロジェクトの実績値。
  Android Studio のバージョンによっては AGP 9.x 対応版が必要になることがある
- `gradle.properties` は参照プロジェクトから流用し `org.gradle.configuration-cache=true` を含む。
  Sync で問題が出たらまずこの行を消して再試行すると切り分けやすい
- compileSdk は参照プロジェクトに合わせて 36（minorApiLevel 1）指定。
  SDK Platform 36 のインストールが必要
- Media3 の `SmbDataSource` / `AudioPlaybackService` は UnstableApi 使用のため
  `@OptIn` を付けている。Media3 のバージョンを上げる場合はここを確認する
- 初回Syncで依存解決に失敗する場合は、ネットワーク（google() / mavenCentral() への到達性）を先に確認する
