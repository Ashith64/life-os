# Life OS — Device Checklist (Samsung M35 5G)

Run these manual checks on the physical phone after installing with `device-test`:

- [ ] Install over USB, open, pass biometric, deny then grant each permission and confirm the health screen updates.
- [ ] Battery set to Unrestricted, then check the 15-minute heartbeat still runs after 2 hours with the screen off.
- [ ] Reboot: confirm workers and Sleep API are re-registered.
- [ ] Leave the phone idle overnight: confirm the morning notification and no gaps in heartbeats (aside from normal Doze, caught up on wake/open).
- [ ] Airplane mode during sync, then restore the network and confirm the retry succeeds.
- [ ] Kill the app from recents, then confirm collection catches up on the next open.
- [ ] Compare screen time with Digital Wellbeing for a full day.
- [ ] Check storage use and the Drive meter after a week.
