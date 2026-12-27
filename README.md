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

### 2. ビルドして端末へインストールする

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

## 免責

本プロジェクトは非公式の個人ツールであり、Nothing Technology Limited および Meta Platforms, Inc. とは関係ありません。Muse アプリの UI ラベルや Nothing OS のキーコード仕様が変更された場合、動作しなくなることがあります。

## License

[MIT](LICENSE)
