# Expenser — Google Play Submission Checklist

## App Details to enter in Play Console

| Field | Value |
|-------|-------|
| **App name** | Expenser - Expense Tracker |
| **Package name** | com.davoyans.expenser |
| **Default language** | English (United States) |
| **App or game?** | App |
| **Free or paid?** | Free |
| **Category** | Finance |
| **Email address** | vahram.davoyan@gmail.com |

---

## 1. Store Listing  ✅ Ready in `listing/`

- [ ] Title (≤30 chars): see `listing/title.txt`
- [ ] Short description (≤80 chars): see `listing/short_description.txt`
- [ ] Full description (≤4000 chars): see `listing/full_description.txt`

---

## 2. Graphics  ✅ Ready in `graphics/`

| Asset | Size | File | Status |
|-------|------|------|--------|
| App icon | 512×512 PNG | `graphics/icon_512.png` | ✅ Generated |
| Feature graphic | 1024×500 PNG | `graphics/feature_graphic_1024x500.png` | ✅ Generated |
| Phone screenshot 1 | 1080×1920 | `graphics/screenshots/01_expense_list.png` | ✅ Generated |
| Phone screenshot 2 | 1080×1920 | `graphics/screenshots/02_add_expense.png` | ✅ Generated |
| Phone screenshot 3 | 1080×1920 | `graphics/screenshots/03_reports.png` | ✅ Generated |
| Phone screenshot 4 | 1080×1920 | `graphics/screenshots/04_line_chart.png` | ✅ Generated |
| Phone screenshot 5 | 1080×1920 | `graphics/screenshots/05_settings.png` | ✅ Generated |
| Phone screenshot 6 | 1080×1920 | `graphics/screenshots/06_drilldown.png` | ✅ Generated |

> **Tip**: Google requires at least 2 phone screenshots. 6 is ideal. You can also add 10-inch tablet screenshots if you want — not required.

---

## 3. Content Rating  ✅ Ready in `listing/content_rating_answers.txt`

- [ ] Complete the IARC questionnaire in Play Console → Content rating
- Expected result: **Everyone / PEGI 3** (no objectionable content)

---

## 4. Privacy Policy  ✅ Ready in `listing/privacy_policy.html`

Google **requires** a privacy policy URL for any app that:
- Requests permissions (location)
- Targets minors

**Steps:**
1. Host `listing/privacy_policy.html` somewhere publicly accessible.
   Options:
   - GitHub Pages (free): put it in a public repo → Settings → Pages
   - Netlify Drop (free): drag-and-drop at https://app.netlify.com/drop
   - Your own domain
2. Enter the public URL in Play Console → Store listing → Privacy policy

---

## 5. App Releases

- [ ] Build signed release APK or AAB:
  ```
  cd C:\BlitzBank_android_app\Expenser
  ./gradlew :app:bundleRelease
  ```
  Output: `app/build/outputs/bundle/release/app-release.aab`

- [ ] Create a keystore if you don't have one:
  ```
  keytool -genkey -v -keystore expenser.jks -alias expenser -keyalg RSA -keysize 2048 -validity 10000
  ```
  Store the keystore safely — you need it for every update forever.

- [ ] Sign the AAB:
  Configure signing in `app/build.gradle.kts`:
  ```kotlin
  signingConfigs {
      create("release") {
          storeFile = file("../expenser.jks")
          storePassword = "your_password"
          keyAlias = "expenser"
          keyPassword = "your_key_password"
      }
  }
  buildTypes {
      release {
          signingConfig = signingConfigs.getByName("release")
          isMinifyEnabled = true
          proguardFiles(...)
      }
  }
  ```

---

## 6. Play Console Steps (in order)

1. Go to https://play.google.com/console
2. Create app → set package name, language, type (App), distribution (Free)
3. **Dashboard** — complete all required tasks shown:
   - [ ] App access → All functions are available without restrictions
   - [ ] Ads → No ads
   - [ ] Content rating → complete IARC questionnaire
   - [ ] Target audience → 18+ (or 13+ is fine too, given no objectionable content)
   - [ ] News apps → Not a news app
   - [ ] COVID-19 apps → Not applicable
   - [ ] Data safety → fill in (see section 7 below)
   - [ ] Government apps → Not applicable
   - [ ] Financial features → Not a loan or trading app
4. **Store listing** → paste title, descriptions, upload graphics
5. **Production** → Create new release → upload AAB → review → rollout

---

## 7. Data Safety (required since 2022)

Answer these in Play Console → Data safety:

| Question | Answer |
|----------|--------|
| Does your app collect or share any user data? | **No** |
| Does your app use location? | **Yes** (approximate, optional, not shared, not stored) |

Location details:
- Type: Approximate location
- Purpose: App functionality (nearest place detection)
- Optional: Yes (users can deny)
- Shared with third parties: No
- Encrypted in transit: N/A (not sent anywhere)

---

## 8. Pricing & Distribution

- [ ] Price: **Free**
- [ ] Countries: Select all, or start with Armenia + neighboring countries
- [ ] Contains ads: **No**
- [ ] In-app purchases: **No**

---

## Screenshot captions (optional but recommended)

| Screenshot | Caption |
|------------|---------|
| 01_expense_list | Track every expense — AMD, USD, or GEL |
| 02_add_expense | Add expenses in seconds |
| 03_reports | See where your money goes — donut chart by category |
| 04_line_chart | 30-day spending trend at a glance |
| 05_settings | Fully customizable categories, places & more |
| 06_drilldown | Drill into any report to see exact expenses |
