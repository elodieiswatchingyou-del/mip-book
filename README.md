# MiP-Book

A Paper 1.21.1 plugin that imports UTF-8 text articles into Minecraft written books.

## Requirements

- Paper 1.21.1
- Java 21

## Install

1. Download the JAR from the GitHub Actions artifact.
2. Put it in the server's `plugins` folder and start the server once.
3. Put UTF-8 `.txt` files in `plugins/MiP-Book/articles/`.
4. Run `/bookimport <filename>` in game.

The file name can be supplied with or without the `.txt` extension. The optional second argument sets the book title.

## Commands

- `/bookimport <filename> [title]` — import an article and give the written book(s) to yourself.
- `/bookimport list` — list available text files.
- `/bookimport reload` — rescan the articles directory.

Alias: `/bookin`

Permission: `mipbook.admin` (default: operators).

## Import behavior

- Reads UTF-8 plain-text files, including Chinese and English.
- Preserves paragraph breaks and wraps long paragraphs across pages.
- Prefers splitting at spaces and punctuation, without splitting surrogate pairs.
- Uses up to 256 UTF-16 characters per page and up to 100 pages per book.
- Articles longer than 100 pages are automatically split into multiple numbered volumes.
- Files are limited to 2 MB. File names are restricted to prevent directory traversal.
- If the inventory is full, extra books are dropped safely at the player's location.

Formatting such as Word styles, images, and PDF layout is not imported; use a UTF-8 `.txt` file.


Build workflow YAML has been validated and corrected.
