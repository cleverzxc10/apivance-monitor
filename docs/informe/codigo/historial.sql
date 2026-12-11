-- Historial de mediciones (registro automático cada N s, 120 s por defecto).
-- El ESP32 toma una muestra por intervalo, la guarda en un búfer PSRAM si no hay red y la sube por
-- lotes a bee-history. La clave (device_id, boot_id, sequence) hace idempotentes los reintentos.

alter table public.bee_devices
  add column if not exists history_interval_s integer not null default 120
    check (history_interval_s between 30 and 3600);

create table if not exists public.bee_reading_history (
  device_id uuid not null references public.bee_devices(id) on delete cascade,
  boot_id text not null check (boot_id ~ '^[0-9a-f]{8,32}$'),
  sequence bigint not null check (sequence >= 0),
  sampled_at timestamptz not null,
  received_at timestamptz not null default clock_timestamp(),
  brood_status text not null,
  brood_temp_c real,
  brood_rh real,
  upper_status text not null,
  upper_temp_c real,
  upper_rh real,
  weight_status text not null,
  weight_kg real,
  accel_status text not null,
  accel_x real,
  accel_y real,
  accel_z real,
  accel_mag real,
  audio_status text not null,
  audio_rms0 real,
  audio_rms1 real,
  rssi_dbm real,
  payload jsonb not null check (jsonb_typeof(payload) = 'object' and pg_column_size(payload) < 16384),
  primary key (device_id, boot_id, sequence)
);

-- Consultas por rango de tiempo y paginación por cursor (sampled_at, boot_id, sequence).
create index if not exists bee_reading_history_device_time
  on public.bee_reading_history (device_id, sampled_at desc);

alter table public.bee_reading_history enable row level security;
revoke all on public.bee_reading_history from public, anon, authenticated;
grant select, insert, update, delete on public.bee_reading_history to service_role;
create policy bee_history_server_only on public.bee_reading_history
  for all to service_role using (true) with check (true);

-- Inserta un lote de paquetes ya validados. Devuelve cuántos eran nuevos.
create or replace function public.bee_store_history(p_device_id uuid, p_payloads jsonb)
returns integer
language sql
security invoker
set search_path = ''
as $$
  with inserted as (
    insert into public.bee_reading_history (
      device_id, boot_id, sequence, sampled_at,
      brood_status, brood_temp_c, brood_rh, upper_status, upper_temp_c, upper_rh,
      weight_status, weight_kg, accel_status, accel_x, accel_y, accel_z, accel_mag,
      audio_status, audio_rms0, audio_rms1, rssi_dbm, payload)
    select p_device_id, p ->> 'boot_id', (p ->> 'sequence')::bigint, (p ->> 'sampled_at')::timestamptz,
      p -> 'brood' ->> 'status', (p -> 'brood' ->> 'temperature_c')::real, (p -> 'brood' ->> 'humidity_rh')::real,
      p -> 'upper' ->> 'status', (p -> 'upper' ->> 'temperature_c')::real, (p -> 'upper' ->> 'humidity_rh')::real,
      p -> 'weight' ->> 'status',
      case when p -> 'weight' ->> 'status' = 'ok' and (p -> 'weight' ->> 'calibrated')::boolean
           then (p -> 'weight' ->> 'kg')::real end,
      p -> 'acceleration' ->> 'status', (p -> 'acceleration' ->> 'x_ms2')::real, (p -> 'acceleration' ->> 'y_ms2')::real,
      (p -> 'acceleration' ->> 'z_ms2')::real, (p -> 'acceleration' ->> 'magnitude_ms2')::real,
      p -> 'audio' ->> 'status', (p -> 'audio' ->> 'rms_channel0')::real, (p -> 'audio' ->> 'rms_channel1')::real,
      (p -> 'network' ->> 'rssi_dbm')::real, p
    from jsonb_array_elements(p_payloads) as p
    on conflict (device_id, boot_id, sequence) do nothing
    returning 1
  )
  select count(*)::integer from inserted;
$$;

-- Serie agregada: unidades 5min, 15min, hour (date_bin) o day, week, month (calendario en p_tz).
create or replace function public.bee_history_series(
  p_device_id uuid, p_from timestamptz, p_to timestamptz, p_unit text, p_tz text default 'UTC')
returns table (
  bucket timestamptz, n integer,
  brood_temp_avg real, brood_temp_min real, brood_temp_max real,
  brood_rh_avg real, brood_rh_min real, brood_rh_max real,
  upper_temp_avg real, upper_temp_min real, upper_temp_max real,
  upper_rh_avg real, upper_rh_min real, upper_rh_max real,
  delta_avg real, delta_min real, delta_max real,
  weight_avg real, weight_min real, weight_max real,
  accel_avg real, accel_min real, accel_max real,
  rms0_avg real, rms0_min real, rms0_max real,
  rms1_avg real, rms1_min real, rms1_max real,
  rssi_avg real, rssi_min real, rssi_max real)
language sql
stable
security invoker
set search_path = ''
as $$
  select b,
    count(*)::integer,
    avg(brood_temp_c)::real, min(brood_temp_c), max(brood_temp_c),
    avg(brood_rh)::real, min(brood_rh), max(brood_rh),
    avg(upper_temp_c)::real, min(upper_temp_c), max(upper_temp_c),
    avg(upper_rh)::real, min(upper_rh), max(upper_rh),
    avg(brood_temp_c - upper_temp_c)::real, min(brood_temp_c - upper_temp_c), max(brood_temp_c - upper_temp_c),
    avg(weight_kg)::real, min(weight_kg), max(weight_kg),
    avg(accel_mag)::real, min(accel_mag), max(accel_mag),
    avg(audio_rms0)::real, min(audio_rms0), max(audio_rms0),
    avg(audio_rms1)::real, min(audio_rms1), max(audio_rms1),
    avg(rssi_dbm)::real, min(rssi_dbm), max(rssi_dbm)
  from (
    select h.*,
      case p_unit
        when '5min' then date_bin(interval '5 minutes', h.sampled_at, timestamptz '2000-01-01 00:00Z')
        when '15min' then date_bin(interval '15 minutes', h.sampled_at, timestamptz '2000-01-01 00:00Z')
        when 'hour' then date_trunc('hour', h.sampled_at)
        when 'day' then date_trunc('day', h.sampled_at, p_tz)
        when 'week' then date_trunc('week', h.sampled_at, p_tz)
        when 'month' then date_trunc('month', h.sampled_at, p_tz)
      end as b
    from public.bee_reading_history h
    where h.device_id = p_device_id and h.sampled_at >= p_from and h.sampled_at < p_to
  ) s
  group by b
  order by b;
$$;

-- Estadísticos del periodo por variable, más cobertura (para disponibilidad).
create or replace function public.bee_history_stats(p_device_id uuid, p_from timestamptz, p_to timestamptz)
returns table (
  n integer, first_at timestamptz, last_at timestamptz,
  brood_temp_n integer, brood_temp_avg real, brood_temp_min real, brood_temp_max real, brood_temp_sd real,
  brood_rh_n integer, brood_rh_avg real, brood_rh_min real, brood_rh_max real, brood_rh_sd real,
  upper_temp_n integer, upper_temp_avg real, upper_temp_min real, upper_temp_max real, upper_temp_sd real,
  upper_rh_n integer, upper_rh_avg real, upper_rh_min real, upper_rh_max real, upper_rh_sd real,
  delta_n integer, delta_avg real, delta_min real, delta_max real, delta_sd real,
  weight_n integer, weight_avg real, weight_min real, weight_max real, weight_sd real,
  accel_n integer, accel_avg real, accel_min real, accel_max real, accel_sd real,
  rms0_n integer, rms0_avg real, rms0_min real, rms0_max real, rms0_sd real,
  rms1_n integer, rms1_avg real, rms1_min real, rms1_max real, rms1_sd real,
  rssi_n integer, rssi_avg real, rssi_min real, rssi_max real, rssi_sd real,
  sensors_ok integer, sensors_total integer)
language sql
stable
security invoker
set search_path = ''
as $$
  select count(*)::integer, min(sampled_at), max(sampled_at),
    count(brood_temp_c)::integer, avg(brood_temp_c)::real, min(brood_temp_c), max(brood_temp_c), stddev_samp(brood_temp_c)::real,
    count(brood_rh)::integer, avg(brood_rh)::real, min(brood_rh), max(brood_rh), stddev_samp(brood_rh)::real,
    count(upper_temp_c)::integer, avg(upper_temp_c)::real, min(upper_temp_c), max(upper_temp_c), stddev_samp(upper_temp_c)::real,
    count(upper_rh)::integer, avg(upper_rh)::real, min(upper_rh), max(upper_rh), stddev_samp(upper_rh)::real,
    count(brood_temp_c - upper_temp_c)::integer, avg(brood_temp_c - upper_temp_c)::real,
      min(brood_temp_c - upper_temp_c), max(brood_temp_c - upper_temp_c), stddev_samp(brood_temp_c - upper_temp_c)::real,
    count(weight_kg)::integer, avg(weight_kg)::real, min(weight_kg), max(weight_kg), stddev_samp(weight_kg)::real,
    count(accel_mag)::integer, avg(accel_mag)::real, min(accel_mag), max(accel_mag), stddev_samp(accel_mag)::real,
    count(audio_rms0)::integer, avg(audio_rms0)::real, min(audio_rms0), max(audio_rms0), stddev_samp(audio_rms0)::real,
    count(audio_rms1)::integer, avg(audio_rms1)::real, min(audio_rms1), max(audio_rms1), stddev_samp(audio_rms1)::real,
    count(rssi_dbm)::integer, avg(rssi_dbm)::real, min(rssi_dbm), max(rssi_dbm), stddev_samp(rssi_dbm)::real,
    (count(*) filter (where brood_status = 'ok') + count(*) filter (where upper_status = 'ok')
      + count(*) filter (where weight_status = 'ok') + count(*) filter (where accel_status = 'ok')
      + count(*) filter (where audio_status = 'ok'))::integer,
    (count(*) * 5)::integer
  from public.bee_reading_history
  where device_id = p_device_id and sampled_at >= p_from and sampled_at < p_to;
$$;

-- Huecos entre registros consecutivos mayores que p_threshold_s (desconexiones o reinicios).
create or replace function public.bee_history_gaps(
  p_device_id uuid, p_from timestamptz, p_to timestamptz, p_threshold_s integer)
returns table (gap_start timestamptz, gap_end timestamptz, seconds integer)
language sql
stable
security invoker
set search_path = ''
as $$
  select prev, sampled_at, extract(epoch from sampled_at - prev)::integer
  from (
    select sampled_at, lag(sampled_at) over (order by sampled_at) as prev
    from public.bee_reading_history
    where device_id = p_device_id and sampled_at >= p_from and sampled_at < p_to
  ) t
  where prev is not null and sampled_at - prev > make_interval(secs => p_threshold_s)
  order by prev
  limit 500;
$$;

revoke all on function public.bee_store_history(uuid, jsonb) from public, anon, authenticated;
revoke all on function public.bee_history_series(uuid, timestamptz, timestamptz, text, text) from public, anon, authenticated;
revoke all on function public.bee_history_stats(uuid, timestamptz, timestamptz) from public, anon, authenticated;
revoke all on function public.bee_history_gaps(uuid, timestamptz, timestamptz, integer) from public, anon, authenticated;
grant execute on function public.bee_store_history(uuid, jsonb) to service_role;
grant execute on function public.bee_history_series(uuid, timestamptz, timestamptz, text, text) to service_role;
grant execute on function public.bee_history_stats(uuid, timestamptz, timestamptz) to service_role;
grant execute on function public.bee_history_gaps(uuid, timestamptz, timestamptz, integer) to service_role;

notify pgrst, 'reload schema';
