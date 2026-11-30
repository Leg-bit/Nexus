-- Run in Supabase > SQL Editor
create extension if not exists pg_trgm;

create table if not exists public.songs (
  id          uuid primary key default gen_random_uuid(),
  title       text not null,
  artist      text,
  album       text,
  audio_url   text not null,      -- public URL (Supabase Storage bucket "songs") or any https mp3/m4a/flac
  cover_url   text,
  duration_ms bigint default 0,
  created_at  timestamptz default now()
);

create index if not exists songs_search_idx on public.songs
  using gin ((title || ' ' || coalesce(artist,'') || ' ' || coalesce(album,'')) gin_trgm_ops);

alter table public.songs enable row level security;
create policy "songs are public to read" on public.songs for select using (true);

-- Storage: create a PUBLIC bucket named "songs", upload files, then copy each public URL into audio_url.
