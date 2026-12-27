# Security

## Report a problem
Please **do not open a public issue** for a security problem. Use **Security, Report a vulnerability** on the GitHub page of this repository.
If that button is not there, open an issue that only asks for a private contact, without details.

Helpful: version, Android version, steps, and what an attacker could do. Do not send camera pictures of other people. This is a small project without fixed answer times.

## Supported versions
The project is in early development. Only the newest state of `main` gets repairs.

## What matters most here
- Another app gets camera pictures or alerts without the user's approval, or can keep them after it was taken back.
- An app looks like another one in the approval question.
- Radar blocks or covers the reversing view, or opens a camera again without a tap.
- An old picture or a feature that does not work is shown as live or working.
- Anything leaves the device, or pictures are saved.

## Known limits
- Only approved apps get the panel. What they do with the pictures is outside Radar's control.
- The home screen app receives the small picture of the widget.
- On a player with root or with changed system software, other programs can see everything.
