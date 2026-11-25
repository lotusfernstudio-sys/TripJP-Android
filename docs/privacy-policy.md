# TripJP — Privacy Policy / 私隱政策

_Last updated: 2026-11-26_

## English

TripJP reads Japanese transit IC cards (Suica, PASMO, ICOCA and others) and helps you keep track of a trip in Japan: receipts, tax-free shopping and spending.

### In short

- **We collect no data.** We have no servers, no accounts, no analytics, no advertising and no tracking.
- **What you put into the app stays on your phone.** Nothing is sent to us or anyone else.
- **The app works offline.** It goes online only for the two things under "Internet use" below, and neither sends anything about you.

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

The app connects to the internet only to:

1. **Download a translation model (Android, once).** Goods names are mostly translated by a dictionary built into the app, with no connection. For words it does not know, Google's ML Kit translates on the phone; its language model is downloaded from Google once.
2. **Fetch exchange rates (at most once a day).** When you open the spending screens, the app asks open.er-api.com (ExchangeRate-API) for the day's international reference rates.

These requests carry no card, receipt, spending or personal data. Like any website, the service receiving a request sees your IP address.

**Without internet:** everything except exchange rates works as usual. Spending is converted with the last rates the app received. If the app has never received a rate and you have not typed one, currency conversion is turned off and amounts are shown in yen only. You can always type your own rate instead.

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

TripJP 讀取日本交通系IC卡（Suica、PASMO、ICOCA 等），亦幫你記錄喺日本嘅旅程：收據、免稅購物同開支。

### 簡單講

- **我哋唔收集任何資料。** 冇伺服器、冇帳號、冇分析、冇廣告、冇追蹤。
- **你放入 app 嘅資料只會留喺你部手機。** 唔會傳送畀我哋或者任何人。
- **App 離線都用得。** 只有下面「上網」列出嘅兩件事會上網，兩件事都唔會傳送任何關於你嘅資料。

### 只存喺你部手機嘅資料

| 資料 | 用途 |
|---|---|
| 卡號（IDm）、卡種、餘額、交易紀錄、閘機時間、你自己加嘅車站別名 | 睇返之前讀過嘅卡。由 1.1 版開始，亦會保存由卡讀出嘅原始紀錄，咁卡本身只保留最近約 20 筆都唔會令舊紀錄消失。 |
| 旅程、收據相、由收據讀出嘅文字、貨品、手動記嘅開支、預算（Pro） | 旅程、免稅同開支畫面用。 |
| 匯率同你揀嘅本國貨幣 | 將開支換算做你嘅貨幣，離線時都用得。 |

**備份：** Android 上面，以上資料全部唔會包括喺雲端備份入面。iPhone 上面，旅程同收據相唔會包括喺 iCloud 備份入面；卡資料同車站別名有機會包括喺你自己嘅 iCloud 或電腦備份入面，只有你自己可以存取。

### 相機同相片

相機只會喺你影收據時使用。你亦可以喺相簿揀相，app 只會讀你揀嗰張。收據喺手機上面讀（Android 用 Google ML Kit，iPhone 用 Apple Vision），相片永遠唔會上載。

### 上網

App 只會喺以下情況上網：

1. **下載翻譯模型（Android，一次）。** 大部分貨品名用 app 內置嘅詞典翻譯，唔使上網。詞典唔識嘅字，由 Google ML Kit 喺手機上翻譯；佢嘅語言模型會由 Google 下載一次。
2. **攞匯率（每日最多一次）。** 打開開支畫面時，app 會向 open.er-api.com（ExchangeRate-API）攞當日嘅國際參考匯率。

呢啲連線唔會傳送任何卡、收據、開支或者個人資料。同瀏覽任何網站一樣，接收請求嘅服務會見到你嘅 IP 位址。

**冇網絡時：** 除咗匯率，其他功能全部照常。開支用 app 最後收到嘅匯率換算。如果 app 從來未收過匯率，你又冇自己輸入，貨幣換算就會停用，金額只顯示日圓。你隨時可以自己輸入匯率。

### 通知

旅程提醒（例如離開日本前嘅免稅檢查）係喺你部手機建立嘅本地通知。你可以逐個旅程關閉，或者喺手機設定關閉。

### 購買

TripJP Pro 同打賞經 Google Play 或 Apple App Store 購買，付款由商店處理，我哋睇唔到你嘅付款資料。App 只會向商店查詢你有冇買 Pro。購買受商店自己嘅私隱政策規管。

### 刪除資料

- 喺 app 入面刪除已儲存嘅卡，佢嘅原始紀錄會一齊刪除。
- 喺 app 入面刪除收據、開支或者成個旅程；旅程嘅收據、相片同開支會一齊刪除。
- 解除安裝 app 就會全部刪除。解除安裝唔會取消 Pro 購買，可以經你嘅商店帳號恢復。

### 兒童

本 app 唔係以兒童為對象，亦唔會向任何人收集個人資料。

### 更改

本政策如有更改，會喺呢版公佈，並更新頂部日期。

聯絡：lotusfernstudio@gmail.com
