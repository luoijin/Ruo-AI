# In-App Notices (DRAFT strings)

- **Purpose:** The exact short texts the app shows (privacy sheet, privacy and legal rows, sign-out), in English and Filipino, as resource strings.
- **Audience:** Android engineers and the owner.
- **Status:** NOT legal advice.
- **Last updated:** 2026-12-09
- **Related docs:** [PRIVACY_POLICY](PRIVACY_POLICY.md), [TERMS_OF_USE](TERMS_OF_USE.md), [UI_STYLE](../UI_STYLE.md)

Rules for engineers:
- Show only statements that are TRUE for the shipped build. The demo build uses the "demo" variants below; switch to the "release" variants when the features exist.
- Do not link to external URLs until the policy and terms are published at real URLs. Until then, show the full draft texts from `docs/legal/` inside the app as scrollable text with a "draft" label, loaded from resources.
- Never copy another company's policy text.
- No hue is used to emphasize these texts (see UI_STYLE).

| key | English | Filipino |
|---|---|---|
| `privacy_sheet_title` | before you start. | bago ka magsimula. |
| `privacy_sheet_body` | Your messages and selected photos or files are sent to Ruo AI's server for chat and document processing. Relevant content may also be sent to Google's Gemini API. Original attachments remain on your account (up to 250 MB total) so you can view them after signing in again; deleting your account removes them. Signing out clears only this device's encrypted cache. On the free tier, Google may use submitted content to improve its products. Please don't enter sensitive personal information such as passwords, ID numbers or health details. | Ipinapadala sa server ng Ruo AI ang mga mensahe at napili mong larawan o file para sa chat at pagproseso ng dokumento. Maaari ring ipadala sa Gemini API ng Google ang kaugnay na nilalaman. Nananatili sa iyong account ang mga orihinal na attachment (hanggang 250 MB sa kabuuan) para matingnan mo muli pagkatapos mag-sign in; inaalis ang mga ito kapag binura mo ang iyong account. Binubura ng pag-sign out ang naka-encrypt na cache sa device na ito. Sa libreng bersyon, maaaring gamitin ng Google ang isinumiteng nilalaman para mapabuti ang mga produkto nito. Huwag maglagay ng sensitibong personal na impormasyon, gaya ng password, numero ng ID o detalye ng kalusugan. |
| `privacy_sheet_confirm` | i understand | naiintindihan ko |
| `privacy_sheet_more` | read the full policy | basahin ang buong patakaran |
| `settings_terms` | terms of use | mga tuntunin ng paggamit |
| `settings_signout_title` | sign out? | mag-sign out? |
| `settings_signout_body` | This removes the local copy of your conversations and attachment cache from this device. Your account conversations and attachments remain available after you sign in again. Messages that have not been sent will be lost. | Aalisin nito sa device na ito ang lokal na kopya ng mga usapan at cache ng attachment. Mananatili sa account mo ang mga usapan at attachment para makita muli pagkatapos mag-sign in. Mawawala ang mga mensaheng hindi pa naipapadala. |
| `settings_delete_account_body` | This deletes your account and its conversations, messages, and attached files from Ruo AI's active systems. Database-backup retention is not finalized. | Buburahin nito sa mga aktibong system ng Ruo AI ang account, mga usapan, mensahe, at kalakip na file mo. Hindi pa pinal ang pagpapanatili ng mga backup ng database. |
| `settings_about_licenses` | open-source licences | mga lisensya ng open-source |