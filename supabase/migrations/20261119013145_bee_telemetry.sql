create table public.bee_devices (
  id uuid primary key,
  name text not null check (char_length(name) between 1 and 80),
  write_token_hash text not null check (write_token_hash ~ '^[0-9a-f]{64}$'),
  read_token_hash text not null check (read_token_hash ~ '^[0-9a-f]{64}$'),
  enabled boolean not null default true,
  created_at timestamptz not null default now()
);

create table public.bee_latest_readings (
  device_id uuid primary key references public.bee_devices(id) on delete cascade,
  boot_id text not null,
  sequence bigint not null check (sequence >= 0),
  payload jsonb not null check (
    jsonb_typeof(payload) = 'object' and payload ->> 'schema_version' = '1'
    and pg_column_size(payload) < 16384
  ),
  received_at timestamptz not null default clock_timestamp()
);

-- Los clientes acceden por funciones que autentican capacidades distintas
-- de escritura y lectura. Las tablas solo son accesibles desde el servidor.
alter table public.bee_devices enable row level security;
alter table public.bee_latest_readings enable row level security;
revoke all on public.bee_devices, public.bee_latest_readings from public, anon, authenticated;
grant select, insert, update, delete on public.bee_devices, public.bee_latest_readings to service_role;

create function public.bee_ingest_reading(p_device_id uuid, p_payload jsonb)
returns setof public.bee_latest_readings
language sql
security invoker
set search_path = ''
as $$
  insert into public.bee_latest_readings as current_reading
    (device_id, boot_id, sequence, payload, received_at)
  values
    (p_device_id, p_payload ->> 'boot_id', (p_payload ->> 'sequence')::bigint,
     p_payload, clock_timestamp())
  on conflict (device_id) do update
  set boot_id = excluded.boot_id,
      sequence = excluded.sequence,
      payload = excluded.payload,
      received_at = excluded.received_at
  where current_reading.boot_id <> excluded.boot_id
     or current_reading.sequence < excluded.sequence
  returning current_reading.*;
$$;

revoke all on function public.bee_ingest_reading(uuid, jsonb) from public, anon, authenticated;
grant execute on function public.bee_ingest_reading(uuid, jsonb) to service_role;

alter publication supabase_realtime add table public.bee_latest_readings;
notify pgrst, 'reload schema';
