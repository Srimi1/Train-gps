-- Run after the migration in a disposable database as its owner.
begin;
do $$
declare
    trip_key text := 'IN:IR:15126:' || (now() at time zone 'Asia/Kolkata')::date;
    version_id text := '2026.12.4';
    devices uuid[] := array[gen_random_uuid(), gen_random_uuid(), gen_random_uuid()];
    rides uuid[] := array[gen_random_uuid(), gen_random_uuid(), gen_random_uuid()];
    stamp bigint := (extract(epoch from now()) * 1000)::bigint;
    received jsonb;
    reports jsonb;
    last_accuracy double precision := 16;
begin
    assert not has_function_privilege('anon', 'public.community_report(uuid,uuid,text,text,jsonb)', 'EXECUTE');
    assert not has_function_privilege('authenticated', 'public.community_positions(text)', 'EXECUTE');
    assert not has_table_privilege('anon', 'community_private.samples', 'SELECT');
    assert public.community_positions(version_id)->>'status' = 'disabled';

    update community_private.config set enabled = true, monthly_call_limit = 100;
    insert into community_private.journeys values (
        trip_key, version_id, 200, now() - interval '1 hour', now() + interval '2 hours'
    );
    for i in 1..3 loop
        insert into community_private.invites(code, trip) values (devices[i], trip_key);
        received := public.community_report(devices[i], rides[i], trip_key, version_id, jsonb_build_array(
            jsonb_build_object('ts_ms', stamp - 24500, 'km', 49.5 + .01 * i, 'acc', last_accuracy),
            jsonb_build_object('ts_ms', stamp - 4500, 'km', 50 + .01 * i, 'acc', last_accuracy)
        ));
        assert received->>'status' = 'ok' and (received->>'accepted')::int = 2, received::text;
        reports := public.community_positions(version_id)->'positions';
        if i < 3 then assert jsonb_array_length(reports) = 0, 'Too few phones produced a public position'; end if;
    end loop;
    assert jsonb_array_length(reports) = 1, reports::text;
    assert reports->0->>'source' = 'COMMUNITY';
    assert not (reports->0 ? 'code' or reports->0 ? 'ride' or reports->0 ? 'acc');
    assert abs((reports->0->>'km')::float8 - 50.02) < 0.001;
    assert jsonb_array_length(public.community_positions('2026.12.5')->'positions') = 0;

    received := public.community_report(devices[1], gen_random_uuid(), trip_key, version_id, '[{}]'::jsonb);
    assert received->>'status' = 'not_enrolled', 'Invite accepted a second ride';
    received := public.community_report(devices[1], rides[1], trip_key, version_id, '[{}]'::jsonb);
    assert received->>'status' = 'slow_down', 'Duplicate report was not throttled';

    insert into community_private.railway_positions values (
        trip_key, 50.1, now() - interval '2 seconds', now() + interval '28 seconds', 'HOLDING'
    );
    reports := public.community_positions(version_id)->'positions';
    assert reports->0->>'source' = 'RAILWAY' and reports->0->>'motion' = 'HOLDING', reports::text;
    update community_private.railway_positions set km = 100 where trip = trip_key;
    assert jsonb_array_length(public.community_positions(version_id)->'positions') = 0,
        'Large railway/GPS discrepancy should suppress the live position';
    delete from community_private.railway_positions where trip = trip_key;
    assert public.community_revoke(devices[3], rides[3]);
    assert jsonb_array_length(public.community_positions(version_id)->'positions') = 0;
    assert not exists (select 1 from community_private.samples where code = devices[3]);

    update community_private.samples set observed_at = observed_at - interval '5 minutes';
    perform public.community_maintain();
    assert not exists (select 1 from community_private.samples);

    update community_private.config set monthly_call_limit = 1;
    assert public.community_positions(version_id)->>'status' = 'limit';
end
$$;
rollback;
