# HomeTint Privacy Policy

Effective: 29 November 2026

This policy explains what personal information the HomeTint app and the HomeTint community server handle, why, for
how long, and what your rights are. It is written to the strictest requirements among privacy laws and applies the
same standard to every user. It covers the EU and UK General Data Protection Regulation (GDPR), China's Personal
Information Protection Law (PIPL), California's CCPA/CPRA, Brazil's LGPD, Japan's APPI, Canada's PIPEDA, Korea's PIPA
and Australia's Privacy Act.

When a community server shows this page, it fills in its operator and contact below. The official server is run by
汐見未央 (ShiomiMio), mio@shiomi.moe. Servers set up by others are their operators' responsibility.

- This server: {server}
- Operator (personal information handler, data controller): {operator}
- Contact: {contact}

## 1. In short

- The HomeTint app itself collects and uploads no personal information: no analytics, ads or crash reports.
- The app uses the network in two places only: the community features (which Settings can switch off), and loading
  the author's avatar from GitHub when you open About (at most once a week). Browsing and downloading need no account, and the server
  doesn't record who you are.
- If you sign in to the community with GitHub, the server keeps your GitHub user name and user number, and the
  libraries you upload, your likes, favourites and reports.
- We don't sell, rent or share your personal information, and don't use it for ads or profiling.
- You can export your data and delete your account at any time.

## 2. The HomeTint app

The app handles the following on your device. None of it leaves the device unless you make it:

- your settings, icon libraries, icon pictures and backups, in the app's own storage;
- the names and icons of installed apps, to make icons from them;
- features that need root (restarting the launcher, colour icons in system screens, moving over from other
  launchers) run only when you use them and read or write only the files they need;
- logs, backups or icon packs you export, which you save or share yourself;
- automatic backups, written only to the folder you choose;
- searching the community catalog, which happens on the device: what you search for is never sent to the server;
- opening About loads the author's avatar from GitHub (github.com and
  avatars.githubusercontent.com) at most once a week and keeps it on the device. The request carries nothing about
  you; as with any website, GitHub sees your IP address and the app's version string (User-Agent).

With the community libraries switched off (Settings › General), the app doesn't connect to community servers.

## 3. What the community server handles

| Information | When | Why |
|---|---|---|
| GitHub user name and user number | When you sign in with GitHub | To identify your account and show who uploaded a library |
| Session credential (only its hash is kept) | When you sign in | To keep you signed in |
| Libraries you upload and their details (name, author, description, licence, homepage, previews) | When you upload | To show them publicly and offer them for download |
| Likes | When you like a library | Only each library's total is shown, never who liked it |
| Favourites | When you keep a library | Visible only to you |
| Ways to support you (name and link, chain address or payment code picture) | When you add them | Shown publicly with your libraries. Payment codes usually carry your payee name: add only what you want public |
| Reports (reason and note) | When you report | To handle infringing or abusive content |
| When your account is to be deleted | When you ask for deletion | To delete it when the time comes |

We don't collect:

- passwords;
- GitHub tokens (used once at sign-in to read your user name, then revoked);
- e-mail addresses, IP addresses, device identifiers, location or contacts;
- any sensitive personal information.

The server doesn't record visitors' IP addresses. Abuse limits count briefly in memory and are never written to disk.
The reverse proxy in front of the server keeps no access logs.

## 4. Legal bases

- **Contract** (GDPR Art. 6(1)(b), LGPD Art. 7(V)): to provide your account, uploads, likes, favourites and ways to support you.
- **Legitimate interests** (GDPR Art. 6(1)(f)): to prevent abuse, handle reports and keep the service secure.
- **Consent**: only for the cross-border transfer in section 7, where separate consent is required (such as
  mainland China). You can withdraw it at any time by deleting your account. Withdrawal doesn't affect the lawfulness
  of processing before it.

We make no automated decisions with legal or similarly significant effects on you. One automatic step is worth
mentioning: a library reported by a set number of different users is hidden until a person reviews it. You can
appeal to the operator.

## 5. What is public

Once you upload a library, the following are public:

- the library and its details;
- your GitHub user name;
- its total likes;
- your ways to support you, if you added any.

A library you upload for yourself only stays out of the catalog; only you see it.

Don't put personal information you don't want public in a library's name, description or pictures.

## 6. How long we keep it

- **Account information, libraries, likes, favourites and ways to support you**: until you delete them or your account.
- **Libraries for yourself only**: at most {privateDays} days after you upload them or make them private; then they are
  deleted.
- **Payment code pictures no longer used**: deleted a day later.
- **Sessions**: at most 90 days; deleted at once when you sign out.
- **Account deletion**:
  - At once: your libraries leave the catalog and your sign-ins on other devices end.
  - After {deleteDays} days: everything about you is deleted for good, including library files, likes, favourites,
    ways to support you (with payment code pictures) and sessions. Reports you made stay so the reported content can still be handled, but no longer name
    your account.
  - Within those {deleteDays} days you can take the deletion back in the app; signing in again also takes it back.
- **Reports**: deleted with the reported content once it has been handled or removed.
- **Operator backups**: kept at most 30 days, then overwritten.

Information deleted when its time comes cannot be recovered.

## 7. Where it is stored, and transfers

The official server stores data in Osaka, Japan, on a virtual server rented from StarryDNS (a Hong Kong company).
Files are served by that server itself, with no content delivery network in between. If you use the community from
another country or region, your information is transferred to Japan.

- **European Economic Area and UK**: the European Commission has found that Japan protects data adequately (an
  adequacy decision).
- **Mainland China**: under PIPL Art. 39 we ask for your separate consent to the transfer before you first sign in.
  The overseas recipient's name and contact are at the top of this page, and you can exercise your rights with it as
  this policy describes.
- **Elsewhere**: we make sure recipients protect your information to the standard of this policy.

## 8. Your rights

Wherever you are, you have these rights:

- **Access and portability**: in the app's community account menu, Export my data gives you a JSON file with
  everything the server keeps about you.
- **Correction**: your user name comes from GitHub; a library's details change when you upload it again; your ways to
  support you can be changed at any time.
- **Deletion**: delete single libraries, or your whole account, in the app.
- **Withdrawing consent, restriction, objection**: by deleting your account or contacting the operator.
- **No discrimination** (CCPA): you won't be refused the service for using your rights.
- **Complaint**: you can complain to your data protection authority, for example an EU member state's authority, the
  UK ICO, China's cyberspace administration or Brazil's ANPD.

For anything the app can't do, use the contact above. We reply within 15 days and at the latest within 30. To confirm
it's you, we may ask you to act while signed in, or to show that you control the GitHub account.

**California residents**: in the past 12 months we have not sold or "shared" (for cross-context behavioural
advertising) any personal information, and we won't. We don't process sensitive personal information.

## 9. Children

Community accounts are not meant for children under 14, or the higher age of digital consent where that applies (up
to 16). Younger users may use them only with a parent's or guardian's consent. GitHub, which you sign in with, has its
own age requirements.

If we learn that a child's information was collected without a guardian's consent, we delete it promptly. Guardians
can reach us at the contact above.

## 10. Security

- All traffic uses HTTPS, and the app sends its sign-in credential only to the source server itself.
- The server keeps only hashes of session credentials, and the app keeps its session encrypted with an Android
  Keystore key.
- Uploaded files are served only by content hash. The app checks every download's size and SHA-256 and checks and
  redraws every picture before importing.

If a breach puts your rights at risk, we will tell you and the authorities as the applicable laws require.

## 11. Third parties

- **GitHub**, for signing in: you confirm on GitHub's page, and GitHub handles your information under its privacy
  statement. The server asks for no scopes and reads only your user name and user number. The About page also
  loads the author's avatar from GitHub (see section 2).
- **The services your ways to support you point to** (such as Ko-fi, GitHub Sponsors, 爱发电, WeChat Pay or Alipay) are run by their operators. HomeTint handles
  no money and sees no payment details.
- We give your personal information to no other party, unless the law requires it.

## 12. Changes

When this policy changes, we update its effective date. Changes that materially affect your rights are announced on
the app's community page in advance.

## 13. Contact

For any question about this policy or your personal information: {contact}
