# Data safety answers

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No.** Sortbox has no internet permission and no SDKs that send data. |
| Is all user data encrypted in transit? | Not applicable: nothing is transmitted. |
| Do you provide a way for users to request that their data be deleted? | Yes: uninstalling removes all app data. Messages are in Android's SMS store and can be deleted in the app. |

Notes for the reviewer field:

- Messages, contacts and settings are processed **on the device only**.
- Backups are written to a file the user picks. They can be encrypted with a password (AES-256-GCM).
- "Report spam" only opens a pre-filled text to TRAI's 1909 number, which the user sends themselves.
- "Track" and "Live status" buttons open links in the user's browser.
