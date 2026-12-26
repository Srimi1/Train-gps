-- Only a trusted railway data importer may write assignments for an enrolled trip.
create table community_private.platform_assignments (
    trip text not null references community_private.journeys on delete cascade,
    stop_seq integer not null check (stop_seq >= 0),
    station_code text not null check (station_code ~ '^[A-Z0-9-]{1,12}$'),
    platform text not null check (platform ~ '^[A-Z0-9]{1,6}$'),
    observed_at timestamptz not null,
    expires_at timestamptz not null,
    primary key (trip, stop_seq),
    check (expires_at > observed_at and expires_at <= observed_at + interval '3 minutes')
);
alter table community_private.platform_assignments enable row level security;
revoke all on community_private.platform_assignments from public, anon, authenticated;

create or replace function community_private.pilot_read(p_pass uuid, p_catalog text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare selected community_private.journeys; feed jsonb; filtered jsonb;
    assignments jsonb := '[]'::jsonb;
begin
    select j.* into selected from community_private.viewer_passes v
    join community_private.journeys j on j.trip = v.trip
    where v.digest = sha256(convert_to(p_pass::text, 'UTF8')) and j.catalog = p_catalog
        and now() between j.opens_at and j.closes_at;
    if not found then return jsonb_build_object('status', 'not_enrolled', 'positions', '[]'::jsonb); end if;
    feed := public.community_positions(p_catalog);
    select coalesce(jsonb_agg(
        case when selected.simulated then jsonb_set(item, '{source}', '"SIMULATED"'::jsonb)
             else item end
    ), '[]'::jsonb) into filtered
    from jsonb_array_elements(feed->'positions') item
    where item->>'trip' = selected.trip
        and (not selected.simulated or item->>'source' = 'COMMUNITY');
    if not selected.simulated and feed->>'status' = 'ok' then
        select coalesce(jsonb_agg(jsonb_build_object(
            'source', 'RAILWAY', 'trip', selected.trip, 'catalog', selected.catalog,
            'station', station_code, 'stop_seq', stop_seq, 'platform', platform,
            'observed_ms', (extract(epoch from observed_at) * 1000)::bigint,
            'expires_ms', (extract(epoch from expires_at) * 1000)::bigint
        )), '[]'::jsonb) into assignments
        from community_private.platform_assignments
        where trip = selected.trip and observed_at <= now() and expires_at > now();
    end if;
    return jsonb_build_object('status', feed->>'status', 'positions', filtered, 'platforms', assignments);
end;
$$;
