-- Run in a disposable database with the private pilot migrations installed.
begin;
do $$
declare
    pass uuid := gen_random_uuid();
    service text := 'IN:IR:15126:2026-12-30';
    response jsonb;
begin
    assert not has_table_privilege('anon','community_private.platform_assignments','SELECT');
    assert not has_table_privilege('authenticated','community_private.platform_assignments','INSERT');
    update community_private.config set enabled = true where id;
    insert into community_private.journeys values
        (service, '2026.12.4', 233, now() - interval '5 minutes', now() + interval '4 hours', false);
    insert into community_private.viewer_passes values (sha256(convert_to(pass::text, 'UTF8')), service);
    insert into community_private.platform_assignments values
        (service, 8, 'BTA', '2A', now(), now() + interval '1 minute'),
        (service, 0, 'PNBE', '5', now() - interval '2 minutes', now() - interval '1 minute');
    response := public.railtrace_pilot_read(pass, '2026.12.4');
    assert jsonb_array_length(response->'platforms') = 1;
    assert response->'platforms'->0->>'platform' = '2A';
    assert response->'platforms'->0->>'station' = 'BTA';
    assert jsonb_array_length(response->'positions') = 0;
    assert public.railtrace_pilot_read(gen_random_uuid(), '2026.12.4')->>'status' = 'not_enrolled';
    update community_private.journeys set simulated = true where trip = service;
    assert public.railtrace_pilot_read(pass, '2026.12.4')->'platforms' = '[]'::jsonb;
end
$$;
rollback;
