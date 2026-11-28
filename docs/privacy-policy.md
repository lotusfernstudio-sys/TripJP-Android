# TripJP — Privacy Policy / 私隱政策

_Last updated: 2026-11-28_

## English

TripJP reads Japanese transit IC cards (Suica, PASMO, ICOCA and others) and helps you keep track of a trip in Japan: receipts, tax-free shopping and spending.

### In short

- **We collect no data.** We have no servers, no accounts, no analytics, no advertising and no tracking. On Android, the Google ML Kit component that reads receipts sends Google some technical diagnostics (see "Google ML Kit" below); it never sends your receipts, cards or spending.
- **What you put into the app stays on your phone.** Nothing is sent to us or anyone else.
- **The app works offline.** It goes online for the two things under "Internet use" below, which send nothing about you. On Android, Google ML Kit also sends the diagnostics described under "Google ML Kit".

### What stays on your phone

| What | Why |
|---|---|
| Card ID (IDm), card type, balance, transaction records, gate times, station nicknames you add | To show cards you scanned before. From version 1.1 the original records read from the card are kept too, so history older than the card's own last ~20 records is not lost. |
| Trips, receipt photos, text read from receipts, goods, hand-entered expenses, budgets (Pro) | For the trip, tax-free and spending screens. |
| Exchange rates and your chosen home currency | To show spending in your currency, also when offline. |

**Backups:** on Android, none of this data is included in cloud backups. On iPhone, trips and receipt photos are excluded from iCloud backup; card data and station nicknames can be part of your own iCloud or computer backup, which only you can access.

### Camera and photos

The camera is used only while you scan a receipt. You can also pick a photo from your gallery; only the photo you pick is read. Receipts are read on the phone itself (Google ML Kit on Android, Apple Vision on iPhone). Photos are never uploaded.

### Internet use

The app itself connects to the internet only to:

1. **Download a translation model (Android, once).** Goods names are mostly translated by a dictionary built into the app, with no connection. For words it does not know, Google's ML Kit translates on the phone; its language model is downloaded from Google once.
2. **Fetch exchange rates (at most once a day).** When you open the spending screens, the app asks open.er-api.com (ExchangeRate-API) for the day's international reference rates.

These requests carry no card, receipt, spending or personal data. Like any website, the service receiving a request sees your IP address.

### Google ML Kit (Android)

On Android, receipts are read and goods names translated by Google ML Kit, on the phone. Receipt photos and the text read from them never leave the phone. ML Kit itself sends Google technical information that Google uses for diagnostics and usage analytics:

- device information (such as manufacturer, model and OS version) and the app's name and version;
- performance and error information (such as how long reading took and error codes);
- the language pair used for translation;
- per-installation identifiers that are not meant to identify you or your device.

Google encrypts this data in transit and says it does not pass it to third parties. The app cannot turn it off. See Google's description: https://developers.google.com/ml-kit/android-data-disclosure. The iPhone app uses Apple Vision instead and sends nothing.

**Without internet:** everything except exchange rates works as usual (Android needs a connection once to download the translation model). Spending is converted with the last rates the app received. If the app has never received a rate and you have not typed one, currency conversion is turned off and amounts are shown in yen only. You can always type your own rate instead.

### Notifications

Trip reminders (for example, a tax-free check before you leave Japan) are local notifications created on your phone. You can turn them off for each trip, or in your phone's settings.

### Purchases

TripJP Pro and tips are bought through Google Play or the Apple App Store. The store handles payment; we never see your payment details. The app only asks the store whether Pro has been purchased. The store's own privacy policy applies to the purchase.

### Deleting your data

- Delete a saved card in the app; its original records are deleted with it.
- Delete a receipt, an expense or a whole trip in the app; a trip's receipts, photos and expenses are deleted with it.
- Uninstall the app to remove everything. Uninstalling does not cancel a Pro purchase; it is restored from your store account.

### Children

The app is not directed at children and collects no personal information from anyone.

### Changes

Any change to this policy will be published on this page, with a new date at the top.

Contact: lotusfernstudio@gmail.com

## 繁體中文

TripJP 讀取日本交通系IC卡（Suica、PASMO、ICOCA 等），並協助你記錄日本旅程：收據、免稅購物及開支。

### 重點

- **我們不收集任何資料。** 沒有伺服器、沒有帳號、沒有分析、沒有廣告、沒有追蹤。在 Android 上，負責讀取收據的 Google ML Kit 元件會向 Google 傳送部分技術診斷資料（見下方「Google ML Kit」），但絕不會傳送你的收據、卡片或開支資料。
- **你輸入 app 的資料只會留在你的手機。** 不會傳送給我們或任何人。
- **App 可離線使用。** 下方「網絡使用」所列的兩項會連接網絡，兩者均不會傳送任何關於你的資料。在 Android 上，Google ML Kit 亦會傳送「Google ML Kit」一節所述的診斷資料。

### 只儲存在你手機的資料

| 資料 | 用途 |
|---|---|
| 卡號（IDm）、卡種、餘額、交易紀錄、閘機時間、你自訂的車站別名 | 查看之前讀取過的卡。由 1.1 版開始，亦會保存從卡片讀出的原始紀錄，即使卡片本身只保留最近約 20 筆，舊紀錄也不會消失。 |
| 旅程、收據相片、從收據讀出的文字、貨品、手動記錄的開支、預算（Pro） | 用於旅程、免稅及開支畫面。 |
| 匯率及你選擇的本國貨幣 | 將開支換算為你的貨幣，離線時亦可使用。 |

**備份：** 在 Android 上，以上資料一律不會包括在雲端備份中。在 iPhone 上，旅程及收據相片不會包括在 iCloud 備份中；卡片資料及車站別名可能包括在你自己的 iCloud 或電腦備份中，只有你本人可以存取。

### 相機及相片

相機只會在你拍攝收據時使用。你亦可以從相簿選擇相片，app 只會讀取你所選的相片。收據在手機上讀取（Android 使用 Google ML Kit，iPhone 使用 Apple Vision），相片絕不會上載。

### 網絡使用

App 本身只會在以下情況連接網絡：

1. **下載翻譯模型（Android，一次）。** 大部分貨品名稱使用 app 內置的詞典翻譯，無須連接網絡。詞典未收錄的字詞，由 Google ML Kit 在手機上翻譯；其語言模型會從 Google 下載一次。
2. **取得匯率（每日最多一次）。** 開啟開支畫面時，app 會向 open.er-api.com（ExchangeRate-API）取得當日的國際參考匯率。

這些連線不會傳送任何卡片、收據、開支或個人資料。與瀏覽任何網站一樣，接收請求的服務會看到你的 IP 位址。

### Google ML Kit（Android）

在 Android 上，收據由 Google ML Kit 在手機上讀取，貨品名稱亦由它翻譯。收據相片及從中讀出的文字絕不會離開手機。ML Kit 本身會向 Google 傳送以下技術資料，供 Google 作診斷及使用分析：

- 裝置資料（例如製造商、型號、系統版本），以及 app 的名稱和版本；
- 效能及錯誤資料（例如讀取所需時間、錯誤代碼）；
- 翻譯所用的語言組合；
- 每次安裝的識別碼，並非用作識別你本人或你的裝置。

Google 在傳輸時會加密這些資料，並表示不會轉交第三方。App 無法關閉此功能。詳情見 Google 的說明：https://developers.google.com/ml-kit/android-data-disclosure 。iPhone 版使用 Apple Vision，不會傳送任何資料。

**沒有網絡時：** 除匯率外，所有功能照常運作（Android 需要連接網絡一次以下載翻譯模型）。開支以 app 最後取得的匯率換算。如果 app 從未取得匯率，而你亦沒有自行輸入，貨幣換算會停用，金額只以日圓顯示。你可隨時自行輸入匯率。

### 通知

旅程提醒（例如離開日本前的免稅檢查）是在你手機上建立的本地通知。你可以逐個旅程關閉，或在手機設定中關閉。

### 購買

TripJP Pro 及打賞經 Google Play 或 Apple App Store 購買，付款由商店處理，我們無法看到你的付款資料。App 只會向商店查詢你是否已購買 Pro。購買受商店本身的私隱政策規管。

### 刪除資料

- 在 app 內刪除已儲存的卡，其原始紀錄會一併刪除。
- 在 app 內刪除收據、開支或整個旅程；旅程的收據、相片及開支會一併刪除。
- 解除安裝 app 即會刪除所有資料。解除安裝不會取消 Pro 購買，可透過你的商店帳號恢復。

### 兒童

本 app 並非以兒童為對象，亦不會向任何人收集個人資料。

### 更改

本政策如有更改，會在本頁公佈，並更新頂部日期。

聯絡：lotusfernstudio@gmail.com
