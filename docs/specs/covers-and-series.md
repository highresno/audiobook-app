# Cover from the web, folder covers and series grouping

## Spec
Prototype: `docs/prototype/index.src.html` (Edit sheet: "Search the web" and "From phone" under the cover; Library "Series" filter: a heading per series with its book count, books in order with their number in front). SPEC.md: "Cover can come from the search results, a web image search result or a local image."

Acceptance criteria:
- [x] The Edit book sheet shows the cover with two small buttons: Search the web and From phone.
- [x] Search the web opens a search inside the sheet, prefilled with title and author. Any words can be typed. Results are covers from Google Books, Apple Books (audiobooks and ebooks) and Open Library, three to a row, taking turns between the sources, each cover once, at most 30.
- [x] Tapping a cover takes that cover only (title and author stay as typed) and returns to the form. Like every cover change it is a preview until Save.
- [x] Cancel goes back to the form. No results says so.
- [x] Importing an MP3 folder whose audio has no picture uses the folder's own cover image: cover, folder, front, albumart or album (any of jpg, jpeg, png, webp), top folder first, or the only image at the top. Images over 15 MB are not covers.
- [x] By series: one heading per series (name and "N books"), series sorted A to Z ignoring case and accents, books by their number (books without one last), the number quietly in front of each title. The count at the top counts series.

Out of scope:
- A general image search engine (Google Images and the like need API keys or scraping). The three book catalogues cover nearly every published audiobook.
- Picking a cover from inside an M4B other than its first picture.

Logic the prototype does not show:
- The folder image only fills in when the audio has no picture: a picture inside the files is usually the publisher's.
- The prototype scrolls each series sideways. The app keeps the library grid under each heading, so a long series shows all its books and the screen scrolls one way.

## Plan
Files to touch:
- `metadata/MetadataSearch.kt` (`covers`), new `metadata/CoverResults.kt`
- new `ui/book/CoverWebSearch.kt`, `ui/book/EditBookSheet.kt`, `ui/components/Fields.kt` (`onSearch`)
- new `importer/FolderCover.kt`, `importer/BookImporter.kt`
- new `ui/library/SeriesGroups.kt`, `ui/library/LibraryScreen.kt`
- `strings.xml`

Reused from the app:
- The metadata parsers, `PendingImage` for the preview, `SearchField`, `SmallButton`, `TextAction`.

Check per step:
1. `CoverResultsTest`, `FolderCoverTest`, `SeriesGroupsTest` pass; ktlint; CI.

Risks:
- iTunes ebook results can be a different edition's cover; they are only offered, never chosen for you.
