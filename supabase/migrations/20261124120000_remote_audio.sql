-- Audio en vivo bajo demanda desde cualquier red.
-- bee-live renueva este plazo mientras alguna app escucha; bee-ingest lo informa al ESP32,
-- que solo entonces sube bloques ADPCM a bee-audio (retransmitidos por Realtime privado).
alter table public.bee_devices
  add column if not exists audio_requested_until timestamptz;

comment on column public.bee_devices.audio_requested_until is
  'Plazo hasta el que alguna app solicitó audio remoto; acceso exclusivo del servidor.';
