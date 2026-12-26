-- A private rider pilot over Supabase PostgREST. Only the narrow RPCs are exposed.
alter table community_private.journeys add column simulated boolean not null default false;

create table community_private.viewer_passes (
    digest bytea primary key check (octet_length(digest) = 32),
    trip text not null references community_private.journeys on delete cascade
);

-- Invited rider and viewer credentials authorize these operations. No raw observations
-- or administrative function is exposed through the Data API.
create function community_private.pilot_read(p_pass uuid, p_catalog text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare selected community_private.journeys; feed jsonb; filtered jsonb;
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
    return jsonb_build_object('status', feed->>'status', 'positions', filtered);
end;
$$;

create function community_private.pilot_submit(
    p_code uuid, p_ride uuid, p_trip text, p_catalog text, p_samples jsonb
) returns jsonb
language plpgsql security definer set search_path = '' as $$
begin
    -- Authenticate the invitation before counting legitimate clients against the application budget.
    if p_ride is null or not exists (
        select 1 from community_private.invites i
        join community_private.journeys j on j.trip = i.trip
        where i.code = p_code and not i.revoked and i.trip = p_trip and j.catalog = p_catalog
          and now() between j.opens_at and j.closes_at and (i.ride is null or i.ride = p_ride)
    ) then
        return jsonb_build_object('status', 'not_enrolled');
    end if;
    if p_samples is null or pg_column_size(p_samples) > 2048 then
        return jsonb_build_object('status', 'invalid');
    end if;
    return public.community_report(p_code, p_ride, p_trip, p_catalog, p_samples);
exception when invalid_text_representation or numeric_value_out_of_range or datetime_field_overflow
    or invalid_parameter_value or invalid_datetime_format then
    return jsonb_build_object('status', 'invalid');
end;
$$;

create function community_private.pilot_stop(p_code uuid, p_ride uuid) returns jsonb
language sql security definer set search_path = '' as $$
    select jsonb_build_object(
        'status', case when p_ride is not null and public.community_revoke(p_code, p_ride)
            then 'ok' else 'not_enrolled' end
    );
$$;

-- Invoker wrappers keep definer functions and all state outside the exposed schema.
create function public.railtrace_pilot_read(p_pass uuid, p_catalog text) returns jsonb
language sql security invoker set search_path = '' as $$
    select community_private.pilot_read(p_pass, p_catalog);
$$;
create function public.railtrace_pilot_report(
    p_code uuid, p_ride uuid, p_trip text, p_catalog text, p_samples jsonb
) returns jsonb
language sql security invoker set search_path = '' as $$
    select community_private.pilot_submit(p_code, p_ride, p_trip, p_catalog, p_samples);
$$;
create function public.railtrace_pilot_stop(p_code uuid, p_ride uuid) returns jsonb
language sql security invoker set search_path = '' as $$
    select community_private.pilot_stop(p_code, p_ride);
$$;

alter table community_private.config enable row level security;
alter table community_private.monthly_usage enable row level security;
alter table community_private.journeys enable row level security;
alter table community_private.invites enable row level security;
alter table community_private.samples enable row level security;
alter table community_private.railway_positions enable row level security;
alter table community_private.viewer_passes enable row level security;
revoke all on all tables in schema community_private from public, anon, authenticated;
revoke execute on all functions in schema community_private from public, anon, authenticated;
grant usage on schema community_private to anon;
grant execute on function community_private.pilot_read(uuid, text) to anon;
grant execute on function community_private.pilot_submit(uuid, uuid, text, text, jsonb) to anon;
grant execute on function community_private.pilot_stop(uuid, uuid) to anon;

revoke execute on function public.railtrace_pilot_read(uuid, text) from public, anon, authenticated;
revoke execute on function public.railtrace_pilot_report(uuid, uuid, text, text, jsonb) from public, anon, authenticated;
revoke execute on function public.railtrace_pilot_stop(uuid, uuid) from public, anon, authenticated;
grant execute on function public.railtrace_pilot_read(uuid, text) to anon;
grant execute on function public.railtrace_pilot_report(uuid, uuid, text, text, jsonb) to anon;
grant execute on function public.railtrace_pilot_stop(uuid, uuid) to anon;

-- Supabase Data API will discover the new invoker functions without a restart.
notify pgrst, 'reload schema';
