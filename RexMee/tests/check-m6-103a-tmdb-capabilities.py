#!/usr/bin/env python3
"""M6-103A regression: host metadata provider is shared across existing entry points."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/rexmee/app"
host = (src / "core/MetadataCapabilityHost.kt").read_text()
expected = {
    "ui/DiscoveryPanel.kt": ["MetadataCapabilityHost.discover("],
    "ui/TmdbSettingsDialog.kt": ["MetadataCapabilityHost.discover("],
    "ui/LibraryMovieMatchPanel.kt": ["MetadataCapabilityHost.searchMovie("],
    "ui/MediaMaintenancePanel.kt": ["MetadataCapabilityHost.searchMovie("],
    "ui/TmdbCandidateReview.kt": ["MetadataCapabilityHost.searchMovie("],
    "core/MediaAutoOrganize.kt": ["MetadataCapabilityHost.searchMovie("],
    "ui/MovieCandidatePosterRows.kt": ["MetadataCapabilityHost.movieTitles("],
    "ui/OrganizeWorkbenchPanel.kt": ["MetadataCapabilityHost.movieDetail(",
                                     "MetadataCapabilityHost.movieImages("],
    "core/MediaScrapeExecution.kt": ["MetadataCapabilityHost.movieDetail(",
                                     "MetadataCapabilityHost.downloadImage("],
    "core/plugins/MediaOrganizerProvider.kt": ["MetadataCapabilityHost.movieDetail(",
                                    "MetadataCapabilityHost.movieTitles(",
                                    "MetadataCapabilityHost.movieImages("],
}
for path, calls in expected.items():
    text = (src / path).read_text()
    for call in calls:
        assert call in text, (path, call)
    for direct in ("TmdbMovieLookup.search(", "TmdbMovieScraper.load(",
                   "TmdbMovieScraper.downloadImage(", "TmdbMovieTitles.load(",
                   "TmdbArtworkGallery.load(", "DiscoveryCatalog.load("):
        assert direct not in text, (path, direct)

for declared in ("metadata.catalog.discover", "metadata.movie.search",
                 "metadata.movie.detail", "metadata.movie.titles",
                 "metadata.movie.images", "metadata.image.download"):
    assert declared in host
assert "builtin.tmdb" in host
assert "imported packages never receive tokens" in host
assert "TmdbMovieLookup.search(" in host
assert "TmdbMovieScraper.load(" in host
assert "TmdbArtworkGallery.load(" in host
assert "TmdbMovieTitles.load(" in host
assert "DiscoveryCatalog.load(" in host
assert "BuiltinTmdbMetadataProvider" in host
assert "store.metadataSnapshot()" in host
assert "applicationId = \"com.rexmee.app\"" in (root / "app/build.gradle.kts").read_text()
assert "CloudWrite" not in host
print("PASS M6-103A: TMDB read-only host capability adapter shared by existing entry points")
