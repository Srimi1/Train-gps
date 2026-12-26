-- Community GPS is independent of the cell tower survey. Enable it only on a pilot project.
create schema if not exists community_private;
revoke all on schema community_private from public, anon, authenticated;

create table community_private.config (
    id boolean primary key default true check (id),
    enabled boolean not null default false,
    monthly_call_limit integer not null default 100000 check (monthly_call_limit between 1 and 425000)
);
insert into community_private.config default values;

create table community_private.monthly_usage (
    month date primary key,
    calls integer not null
);

create table community_private.journeys (
    trip text primary key check (trip ~ '^[A-Z]{2}:[A-Z0-9_-]{1,16}:[0-9]{5}:[0-9]{4}-[0-9]{2}-[0-9]{2}$'),
    catalog text not null,
    total_km double precision not null check (total_km > 0 and total_km <= 10000),
    opens_at timestamptz not null,
    closes_at timestamptz not null check (closes_at > opens_at)
);

-- Issue one invite per independently enrolled rider device. No public self-enrollment.
create table community_private.invites (
    code uuid primary key default gen_random_uuid(),
    trip text not null references community_private.journeys on delete cascade,
    ride uuid,
    revoked boolean not null default false,
    last_request_at timestamptz,
    unique (trip, ride)
);

create table community_private.samples (
    code uuid not null references community_private.invites on delete cascade,
    observed_at timestamptz not null,
    km double precision not null,
    accuracy_m double precision not null,
    primary key (code, observed_at)
);

-- Import only with permission from the feed operator. No end-user writes.
create table community_private.railway_positions (
    trip text primary key references community_private.journeys on delete cascade,
    km double precision check (km between 0 and 10000),
    observed_at timestamptz not null,
    expires_at timestamptz not null,
    motion text not null check (motion in (
        'MOVING','STATION_STOP','HOLDING','STOPPED_UNKNOWN','CANCELLED','DIVERTED'
    )),
    check (expires_at > observed_at and expires_at <= observed_at + interval '3 minutes'),
    check ((km is null) = (motion in ('CANCELLED','DIVERTED')))
);

create function community_private.take_call() returns text
language plpgsql set search_path = '' as $$
declare cap integer; used integer;
begin
    select monthly_call_limit into cap from community_private.config where id and enabled;
    if cap is null then return 'disabled'; end if;
    insert into community_private.monthly_usage (month, calls)
    values (date_trunc('month', now() at time zone 'UTC')::date, 1)
    on conflict (month) do update set calls = monthly_usage.calls + 1
    where monthly_usage.calls < cap
    returning calls into used;
    return case when used is null then 'limit' else 'ok' end;
end;
$$;

create function public.community_maintain() returns void
language sql security definer set search_path = '' as $$
    delete from community_private.samples where observed_at < now() - interval '4 minutes';
    delete from community_private.journeys where closes_at < now() - interval '7 days';
    delete from community_private.monthly_usage where month < (now() at time zone 'UTC')::date - 93;
$$;

-- Clients can retry the same batched readings. A one-time invite stays bound to one ride.
create function public.community_report(
    p_code uuid, p_ride uuid, p_trip text, p_catalog text, p_samples jsonb
) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare gate text; invite community_private.invites; journey community_private.journeys;
    sample record; previous community_private.samples; accepted integer := 0; inserted integer;
begin
    gate := community_private.take_call();
    if gate <> 'ok' then return jsonb_build_object('status', gate); end if;
    if jsonb_typeof(p_samples) is distinct from 'array' then
        return jsonb_build_object('status', 'invalid');
    end if;
    if jsonb_array_length(p_samples) not between 1 and 4 then
        return jsonb_build_object('status', 'invalid');
    end if;
    select * into journey from community_private.journeys where trip = p_trip and catalog = p_catalog
        and now() between opens_at and closes_at;
    if not found then return jsonb_build_object('status', 'not_enrolled'); end if;
    select * into invite from community_private.invites where code = p_code and trip = p_trip for update;
    if not found or invite.revoked or (invite.ride is not null and invite.ride <> p_ride) then
        return jsonb_build_object('status', 'not_enrolled');
    end if;
    if invite.last_request_at > now() - interval '15 seconds' then
        return jsonb_build_object('status', 'slow_down');
    end if;
    if exists (select 1 from community_private.invites where trip = p_trip and ride = p_ride and code <> p_code) then
        return jsonb_build_object('status', 'not_enrolled');
    end if;
    update community_private.invites set ride = p_ride, last_request_at = now() where code = p_code;
    select * into previous from community_private.samples
        where code = p_code order by observed_at desc limit 1;
    for sample in
        select to_timestamp(t.ts_ms / 1000.0) as stamp, t.km, t.acc
        from jsonb_to_recordset(p_samples) as t(ts_ms bigint, km double precision, acc double precision)
        order by t.ts_ms
    loop
        if sample.stamp is null or sample.km is null or sample.acc is null or
            sample.stamp not between now() - interval '90 seconds' and now() + interval '5 seconds' or
            sample.km not between 0 and journey.total_km or sample.acc not between 1 and 60 then
            continue;
        end if;
        if previous.observed_at is not null and
            (sample.stamp <= previous.observed_at or sample.km < previous.km - 0.12 or
            abs(sample.km - previous.km) >
                extract(epoch from sample.stamp - previous.observed_at) * 0.063 + 0.15) then
            continue;
        end if;
        insert into community_private.samples (code, observed_at, km, accuracy_m)
            values (p_code, sample.stamp, sample.km, sample.acc) on conflict do nothing;
        get diagnostics inserted = row_count;
        accepted := accepted + inserted;
        previous.observed_at := sample.stamp;
        previous.km := sample.km;
    end loop;
    perform public.community_maintain();
    return jsonb_build_object('status', 'ok', 'accepted', accepted);
exception when unique_violation then
    return jsonb_build_object('status', 'not_enrolled');
end;
$$;

create function public.community_revoke(p_code uuid, p_ride uuid) returns boolean
language plpgsql security definer set search_path = '' as $$
begin
    update community_private.invites set revoked = true
        where code = p_code and (ride = p_ride or ride is null);
    if not found then return false; end if;
    delete from community_private.samples where code = p_code;
    return true;
end;
$$;

create function public.community_positions(p_catalog text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare gate text; result jsonb;
begin
    gate := community_private.take_call();
    if gate <> 'ok' then return jsonb_build_object('status', gate, 'positions', '[]'::jsonb); end if;
    with recent as (
        select j.trip, j.catalog, s.code, s.km, s.observed_at,
            row_number() over (partition by s.code order by s.observed_at desc) as newest
        from community_private.samples s
        join community_private.invites i using (code)
        join community_private.journeys j using (trip)
        where not i.revoked and j.catalog = p_catalog
            and now() between j.opens_at and j.closes_at
            and s.observed_at > now() - interval '90 seconds'
    ), readings as (
        select n.trip, n.catalog, n.km, n.observed_at, past.km as prior_km, past.observed_at as prior_at
        from recent n
        join lateral (
            select h.km, h.observed_at from recent h
            where h.code = n.code and h.observed_at <= n.observed_at - interval '10 seconds'
            order by h.observed_at desc limit 1
        ) past on true
        where n.newest = 1
    ), projected as (
        select *, greatest(0.0, (km - prior_km) / extract(epoch from observed_at - prior_at)) as kmps,
            min(observed_at) over (partition by trip) as shared_at
        from readings
    ), agreement as (
        select trip, catalog, min(observed_at) as observed_at,
            round(percentile_cont(0.5) within group (
                order by km - kmps * extract(epoch from observed_at - shared_at)
            )::numeric, 2)::float8 as km,
            case when max(kmps) <= 0.001 then 'STOPPED_UNKNOWN' else 'MOVING' end as motion
        from projected
        group by trip, catalog
        having count(*) >= 3
            and max(observed_at) - min(observed_at) <= interval '25 seconds'
            and max(km - kmps * extract(epoch from observed_at - shared_at))
                - min(km - kmps * extract(epoch from observed_at - shared_at)) <= 0.35
            and max(kmps) - min(kmps) <= 0.014
    ), combined as (
        select j.trip, j.catalog, r.km, r.observed_at, r.expires_at, r.motion, 'RAILWAY' as source
        from community_private.railway_positions r
        join community_private.journeys j using (trip)
        where j.catalog = p_catalog and r.observed_at <= now() + interval '5 seconds'
            and r.expires_at > now() and (r.km is null or r.km <= j.total_km)
            and (r.motion in ('CANCELLED','DIVERTED') or not exists (
                select 1 from agreement a where a.trip = j.trip and abs(a.km - r.km) > 3
            ))
        union all
        select a.trip, a.catalog, greatest(0.0, a.km), a.observed_at,
            a.observed_at + interval '90 seconds', a.motion, 'COMMUNITY'
        from agreement a
        where not exists (
            select 1 from community_private.railway_positions r where r.trip = a.trip
                and r.expires_at > now() and r.observed_at <= now() + interval '5 seconds'
        )
    ), bounded as (
        select * from combined order by observed_at desc limit 2000
    )
    select coalesce(jsonb_agg(jsonb_build_object(
        'trip', trip, 'catalog', catalog, 'km', km, 'source', source, 'motion', motion,
        'observed_ms', (extract(epoch from observed_at) * 1000)::bigint,
        'expires_ms', (extract(epoch from expires_at) * 1000)::bigint
    )), '[]'::jsonb) into result from bounded;
    return jsonb_build_object('status', 'ok', 'positions', result);
end;
$$;

revoke execute on function public.community_maintain() from public, anon, authenticated;
revoke execute on function public.community_report(uuid, uuid, text, text, jsonb) from public, anon, authenticated;
revoke execute on function public.community_revoke(uuid, uuid) from public, anon, authenticated;
revoke execute on function public.community_positions(text) from public, anon, authenticated;
grant execute on function public.community_maintain() to service_role;
grant execute on function public.community_report(uuid, uuid, text, text, jsonb) to service_role;
grant execute on function public.community_revoke(uuid, uuid) to service_role;
grant execute on function public.community_positions(text) to service_role;

-- Supabase Cron runs the cleanup even when no phones are connected.
do $$
begin
    if exists (select 1 from pg_extension where extname = 'pg_cron') then
        perform cron.schedule('railtrace-expire-community-gps', '* * * * *', 'select public.community_maintain()');
    end if;
end;
$$;
