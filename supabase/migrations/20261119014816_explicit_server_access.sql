create policy bee_devices_server_only on public.bee_devices
  for all to service_role using (true) with check (true);
create policy bee_readings_server_only on public.bee_latest_readings
  for all to service_role using (true) with check (true);
