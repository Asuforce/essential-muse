# essential-muse

Nothing Phone の Essential Key をダブルクリックしたときに、[Muse from Meta](https://muse.ai)（`com.facebook.aura`）のチャット欄音声入力を起動する軽量 Android アクセシビリティサービスです。

ネットワーク権限を持たず、すべての処理を端末内で完結します。

## 仕組み

Muse の直接音声起動用 Intent（`START_DICTATION`）は署名権限で外部から保護されているため、アクセシビリティサービスで Essential Key の物理スキャンコード（`250`）を検知し、Muse を前面へ出したうえで UI ツリーから音声入力ボタンを探してクリックします。

```mermaid
flowchart LR
    A["Essential Key\n(scanCode=250)"] --> B["EssentialMuseService\nonKeyEvent()"]
    B -->|"450ms以内に2回押下"| C{"Muse が前面?"}
    C -->|"いいえ"| D["Muse を起動\n(com.facebook.aura)"]
    C -->|"はい"| E["UI ツリー探索"]
    D --> E
    E -->|"別タブ表示中"| F["チャットタブをクリック\n(hatch-fixed-tab-chat)"]
    F --> E
    E -->|"音声入力ボタン発見"| G["ACTION_CLICK\n(音声入力 / Voice input)"]
```

## 構成

```text
app/src/main/
├── AndroidManifest.xml                                 # サービス宣言・queries（ネットワーク権限なし）
├── java/app/asuforce/essentialmuse/
│   ├── EssentialMuseService.kt                         # scanCode=250 ダブルクリック検知と Muse UI 操作
│   └── MainActivity.kt                                 # 有効状態の確認・設定画面遷移・テスト実行
└── res/
    ├── drawable/                                       # アプリアイコン用 Vector Drawable（背景・前景・モノクロ）
    ├── mipmap-anydpi/                                  # Adaptive Icon 定義（通常・丸型）
    ├── values/strings.xml                              # 英語リソース
    ├── values-ja/strings.xml                           # 日本語リソース
    └── xml/essential_muse_accessibility.xml            # キーイベント購読と Muse 限定イベント設定
```

## 動作環境

- 確認済み実機: Nothing Phone (3a)（`A059` / Nothing OS 5.0 / Android 17）
- 最小 SDK: Android 14（API 34）
- 対象アプリ: Muse from Meta（`com.facebook.aura`）

## セットアップ

### 1. 標準の Essential Space との競合を解除する

Nothing OS 標準の Essential Key 動作を無効化します（元に戻す場合は `disable-user` を `enable` に変更します）。

```bash
adb shell pm disable-user --user 0 com.nothing.ntessentialspace
adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder
```

`com.nothing.ntessentialrecorder` は Android の Private Space と関連する場合があるため、Private Space を使っている場合は `com.nothing.ntessentialspace` のみ無効化して確認してください。

### 2. アプリをインストールする（Obtainium 推奨）

`main` へのマージごとに署名済み Release APK（1ファイル）が GitHub Releases へ自動公開されます。

```mermaid
flowchart LR
    A["main マージ / 手動実行"] --> B["Release APK workflow"]
    B --> C{"Secrets 検証\n4項目すべて必須"}
    C -->|"未登録"| D["失敗して停止\n(debug APKは出さない)"]
    C -->|"登録済み"| E["署名ビルド & apksigner検証\nversionCode=run_number"]
    E --> F["GitHub Release 公開\n(APK 1ファイル)"]
    F --> G["Obtainium 検知・更新"]
```

1. 端末に [Obtainium](https://github.com/ImranR98/Obtainium) をインストールします。
2. Obtainium でアプリを追加し、ソース URL に `https://github.com/Asuforce/essential-muse` を指定します。
3. 初回インストールを Obtainium 経由で行います（Android 12 以上・`targetSdk = 37`・APK 1ファイルの条件を満たすため、以後は Obtainium によるバックグラウンドのサイレント更新が可能です）。

#### 署名切替時の一度だけの再設定

従来の debug 署名ビルド（`adb install`）から Release 署名ビルドへ切り替える際、署名が異なるため上書き更新できません（不可逆点）。初回のみ以下の順で再設定します。

1. 既存の debug 署名版 Essential Muse をアンインストールする。
2. Obtainium から最新の Release APK をインストールする。
3. ユーザー補助サービスを再有効化する（手順 3）。
4. バッテリー最適化の除外設定をやり直す。

以後は同じ release keystore で署名された APK が配信されるため、アンインストール不要で更新できます。

#### ローカル開発用のビルド（任意）

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 3. アクセシビリティサービスを有効化する

端末の「設定 → ユーザー補助 → Essential Muse」から有効にするか、ADB で直接有効化します。

```bash
SVC="app.asuforce.essentialmuse/app.asuforce.essentialmuse.EssentialMuseService"
CUR=$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')
if [ -z "$CUR" ] || [ "$CUR" = "null" ]; then
  NEW="$SVC"
else
  NEW="$CUR:$SVC"
fi
adb shell settings put secure enabled_accessibility_services "$NEW"
adb shell settings put secure accessibility_enabled 1
adb shell dumpsys deviceidle whitelist +app.asuforce.essentialmuse
```

## リリース署名の初回セットアップ（管理者向け）

対象リポジトリ: `Asuforce/essential-muse`

Release 公開ワークフロー（`.github/workflows/release.yml`）は、以下の GitHub Actions Secrets が 4 つすべて登録されている場合のみ署名済み APK を公開します。1 つでも未登録の場合はエラーで停止し、debug 署名 APK は公開されません。

### 1. release 用 keystore を生成する

リポジトリ外の安全な作業ディレクトリで実行します（`*.jks` / `*.keystore` は `.gitignore` 済みですが、リポジトリには絶対に置かないでください）。

```bash
keytool -genkeypair \
  -v \
  -storetype PKCS12 \
  -keystore essential-muse-release.jks \
  -alias essential-muse \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

### 2. base64 文字列に変換する

```bash
# Linux
base64 -w 0 essential-muse-release.jks > essential-muse-release.jks.b64

# macOS
base64 -i essential-muse-release.jks | tr -d '\n' > essential-muse-release.jks.b64
```

### 3. GitHub Actions Secrets に登録する

`Asuforce/essential-muse` の **Settings → Secrets and variables → Actions → New repository secret** で次の 4 件を登録します。

| Secret 名 | 値 |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | `essential-muse-release.jks.b64` の内容 |
| `RELEASE_KEYSTORE_PASSWORD` | keystore 作成時の store password |
| `RELEASE_KEY_ALIAS` | `essential-muse`（`-alias` に指定した値） |
| `RELEASE_KEY_PASSWORD` | 鍵のパスワード（PKCS12 では store password と同じ値） |

### 4. keystore をバックアップし、作業ファイルを削除する

- `essential-muse-release.jks` とパスワードを、パスワードマネージャー等の暗号化されたオフライン/安全な保管先にバックアップします。
- 不可逆点: keystore またはパスワードを紛失すると同じ署名で APK を再発行できず、再作成すると既存端末でアンインストールとユーザー補助サービスの再設定が再度必要になります。
- バックアップと secret 登録の完了後、作業ディレクトリの `essential-muse-release.jks.b64`（不要なら `.jks` も）を削除します。

### 5. 初回 Release を公開する

secret 登録後、GitHub の **Actions → Release APK → Run workflow**（`main` ブランチ）を実行するか、次の `main` マージで初回 Release が公開されます。

バージョン採番:

- `versionCode`: `GITHUB_RUN_NUMBER`（単調増加）
- `versionName`: `YYYY.MM.DD.<run_number>-<short_sha>`（例: `2027.01.01.1-e099ab0`）
- GitHub Release tag: `v<versionName>`

## 免責

本プロジェクトは非公式の個人ツールであり、Nothing Technology Limited および Meta Platforms, Inc. とは関係ありません。Muse アプリの UI ラベルや Nothing OS のキーコード仕様が変更された場合、動作しなくなることがあります。

## License

[MIT](LICENSE)
