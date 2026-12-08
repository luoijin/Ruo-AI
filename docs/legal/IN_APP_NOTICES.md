# In-App Notices (DRAFT strings)

- **Purpose:** The exact short texts the app shows (privacy sheet, privacy and legal rows, sign-out), in English and Filipino, as resource strings.
- **Audience:** Android engineers and the owner.
- **Status:** NOT legal advice.
- **Last updated:** 2026-12-08
- **Related docs:** [PRIVACY_POLICY](PRIVACY_POLICY.md), [TERMS_OF_USE](TERMS_OF_USE.md), [UI_STYLE](../UI_STYLE.md)

Rules for engineers:
- Show only statements that are TRUE for the shipped build. The demo build uses the "demo" variants below; switch to the "release" variants when the features exist.
- Do not link to external URLs until the policy and terms are published at real URLs. Until then, show the full draft texts from `docs/legal/` inside the app as scrollable text with a "draft" label, loaded from resources.
- Never copy another company's policy text.
- No hue is used to emphasize these texts (see UI_STYLE).

| key | English | Filipino |
|---|---|---|
| `privacy_sheet_title` | before you start. | bago ka magsimula. |
| `privacy_sheet_body` | Your messages are sent to Google's Gemini API to generate replies. On the free tier, Google may use submitted content to improve its products. Please don't enter sensitive personal information such as passwords, ID numbers or health details. | Ipinapadala ang mga mensahe mo sa Gemini API ng Google para makabuo ng sagot. Sa libreng bersyon, maaaring gamitin ng Google ang isinumiteng nilalaman para mapabuti ang mga produkto nito. Huwag maglagay ng sensitibong personal na impormasyon, gaya ng password, numero ng ID o detalye ng kalusugan. |
| `privacy_sheet_confirm` | i understand | naiintindihan ko |
| `privacy_sheet_more` | read the full policy | basahin ang buong patakaran |
| `settings_privacy_title` | privacy. | privacy. |
| `settings_privacy_data_demo` | Conversations are stored encrypted on this device and stored on Ruo AI's server. Deleting a conversation hides it; to request permanent removal, contact ruoai.support@gmail.com. | Naka-encrypt ang mga usapan sa device na ito at nakaimbak din sa server ng Ruo AI. Itinatago lang ng pagbura ng usapan ang mga ito; para humiling ng permanenteng pagbura, makipag-ugnayan sa ruoai.support@gmail.com. |
| `settings_privacy_data_release` | Conversations are stored encrypted on this device and on Ruo AI's server until you delete them or your account. | Naka-encrypt ang mga usapan sa device na ito at nakaimbak din sa server ng Ruo AI hanggang burahin mo ang mga ito o ang account mo. |
| `settings_privacy_policy` | privacy policy | patakaran sa privacy |
| `settings_terms` | terms of use | mga tuntunin ng paggamit |
| `settings_signout_title` | sign out? | mag-sign out? |
| `settings_signout_body` | This removes the local copy of your conversations from this device. Messages that have not been sent will be lost. | Aalisin nito sa device na ito ang lokal na kopya ng mga usapan mo. Mawawala ang mga mensaheng hindi pa naipapadala. |
| `settings_ai_disclaimer` | Ruo AI can make mistakes. Check important information. | Maaaring magkamali ang Ruo AI. Suriin ang mahahalagang impormasyon. |
| `settings_about_licenses` | open-source licences | mga lisensya ng open-source |