-- Already applied to project "Leg-bit". Kept here for reference / re-creating the project.
create extension if not exists pg_trgm with schema extensions;

create table if not exists public.songs (
  id            uuid primary key default gen_random_uuid(),
  title         text not null,
  artist        text,
  album         text,
  audio_url     text not null,   -- public Storage URL or any https mp3/m4a/flac
  cover_url     text,
  duration_ms   bigint default 0,
  format        text,            -- lowercase: flac, mp3, m4a ...
  bit_depth     int,             -- 16 / 24 (lossless)
  sample_rate   int,             -- 44100, 96000 ...
  bitrate_kbps  int,             -- lossy files, e.g. 320
  genre         text,
  year          int,
  plays         bigint not null default 0,   -- raise it by hand to pin popular songs first
  created_at    timestamptz default now(),
  constraint songs_format_check check (format is null or format = lower(format))
);

create index if not exists songs_title_trgm  on public.songs using gin (title  extensions.gin_trgm_ops);
create index if not exists songs_artist_trgm on public.songs using gin (artist extensions.gin_trgm_ops);
create index if not exists songs_album_trgm  on public.songs using gin (album  extensions.gin_trgm_ops);
create index if not exists songs_format_idx  on public.songs (format);
create index if not exists songs_genre_idx   on public.songs (genre);
create index if not exists songs_created_idx on public.songs (created_at desc);

alter table public.songs enable row level security;
create policy "songs are public to read" on public.songs for select using (true);

-- Ranked, typo-tolerant search with format filter and paging. Called by the app.
create or replace function public.search_songs(q text default '', fmt text default null, lim int default 30, off int default 0)
returns setof public.songs language sql stable security invoker set search_path = public, extensions as $$
  select s.* from public.songs s
  where (coalesce(fmt,'') = '' or s.format = lower(fmt))
    and (coalesce(q,'') = ''
      or s.title ilike '%'||q||'%' or coalesce(s.artist,'') ilike '%'||q||'%' or coalesce(s.album,'') ilike '%'||q||'%'
      or similarity(s.title,q) > 0.25 or similarity(coalesce(s.artist,''),q) > 0.25)
  order by case when coalesce(q,'')='' then 0 else greatest(similarity(s.title,q), similarity(coalesce(s.artist,''),q)) end desc,
           s.plays desc, s.created_at desc
  limit least(greatest(lim,1),100) offset greatest(off,0);
$$;
grant execute on function public.search_songs(text,text,int,int) to anon, authenticated;
