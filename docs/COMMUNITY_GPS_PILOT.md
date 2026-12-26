# Community GPS field pilot

Use the [RailTrace GPS Pilot Supabase project](https://supabase.com/dashboard/project/ehxjrelswgijnfaygych). It has its own Free database, private trip and invitation tables, and a one-minute sample cleanup job. The existing RailTrace backend is separate. The pilot app uses the project's publishable key. Each participant needs a trip-bound invitation, and remote viewers need a separate code.

The simulator run uses train 15126, Patna Jn to Banaras, with catalog `2026.12.4`. Simulated positions are labeled **Simulated live · GPS**. The label for actual passenger readings is **Live · Passenger GPS**.

## Set up a physical ride

1. Pick a confirmed Indian Railways journey with three consenting Android riders. Check the actual operating date and planned stops before travel. Use the date the train leaves its origin, including when riders board after midnight.
2. Generate a private set of invitations with the [enrollment tool](../tools/prepare_community_pilot.py). Use a new directory outside Git. Run its `enroll.sql` in the pilot project's SQL Editor. Give each rider one code from `codes.json` and give the remote viewer only the viewer code. Unused codes expire when the journey's pilot window closes.
3. Install the same pilot APK on each phone. Riders open the train in **Search**, choose their station, and tap **Track Onboard (GPS)**. In **Community GPS**, they tap **Share train progress**, enter their invite and origin date, and confirm. The viewer opens **Map**, taps the key icon, enters the viewer code, and follows the same train and date.
4. Verify the separate viewer can see **Live · Passenger GPS** and an update time with its own location off. Compare the reported train position with a known stop or an independent onboard observation. Record update delay, location error, signal gaps and battery use. Ask one rider to tap **Stop sharing** and check that the viewer loses Live when only two reporting phones remain.

Keep billing on Free. The pilot's 12,000 monthly application calls are shared by riders and viewers. Supabase's Free limits still apply. The active pilot uses the Supabase Data API. [Supabase pricing](https://supabase.com/pricing)

Raw readings contain time, rounded route progress, and accuracy. The cleanup job deletes readings older than four minutes once per minute. Stop sharing clears the phone's queue and removes that invitation's samples when the stop request reaches the server. Remove the pilot journey and disable the config after a run if no other pilot is active.

## Repeat validation

The SQL test in [Community GPS verification](../backend/supabase/tests/community_gps.sql) checks quorum, stale reports, revocation, cleanup, and raw table permissions. Current Android tests and simulated rides can exercise the transport. A ride on physical phones is needed to verify real GPS reception along the route.
