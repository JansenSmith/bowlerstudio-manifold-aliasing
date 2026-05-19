# bowlerstudio-manifold-aliasing

A small A/B/C study of three HueForge-exported STL files and how an external open-source repair tool (admesh) can make a non-manifold export importable by BowlerStudio.

## What this repo demonstrates

BowlerStudio's `downloadSTL` factory requires meshes to be manifold (watertight, every edge shared by exactly two triangles, normals consistent, etc.) — a standard and correct requirement for downstream CSG operations. HueForge can, depending on settings, produce STL exports that are not manifold. When that happens, `downloadSTL` rejects the file; downstream BowlerStudio scripts can't use it.

This repo shows three STLs derived from the same HueForge project, demonstrates which load successfully in BowlerStudio and which don't, and shows that the non-loadable one can be repaired with `admesh` into a loadable form.

## The three files

All three are on the [`JansenSmith/ArtPieceSTLs`](https://github.com/JansenSmith/ArtPieceSTLs) release tag [`1.0.0`](https://github.com/JansenSmith/ArtPieceSTLs/releases/tag/1.0.0). The HueForge source is a litho of "Bison couché retournant la tête" from the 1906 Cartailhac & Breuil Altamira atlas.

| asset | provenance | `admesh -fudv` report | BowlerStudio result |
|---|---|---|---|
| **A** [`bisonCouche_aliased.stl`](https://github.com/JansenSmith/ArtPieceSTLs/releases/download/1.0.0/bisonCouche_aliased.stl) | HueForge raw export, `min_detail = 0.3` | 6 disconnected facets, 4 wrongly-oriented normals, 1 part, positive volume | NOT_MANIFOLD |
| **B** [`bisonCouche_Front_242x175.stl`](https://github.com/JansenSmith/ArtPieceSTLs/releases/download/1.0.0/bisonCouche_Front_242x175.stl) | HueForge raw export, `min_detail = 0.2` (same project as A, only this setting changed) | 0 disconnected facets, 0 holes | loads cleanly |
| **C** [`bisonCouche_admesh_fix.stl`](https://github.com/JansenSmith/ArtPieceSTLs/releases/download/1.0.0/bisonCouche_admesh_fix.stl) | admesh-repaired version of **A** (see "The Fix" below) | 0 disconnected facets after repair | loads cleanly |

## The HueForge `min_detail` parameter

`min_detail` is a millimeter value controlling the smallest feature size HueForge's tessellator will resolve in the output mesh — analogous to a "pixel size" for the 3D mesh. A smaller value yields a finer mesh with more triangles; a larger value yields a coarser mesh with fewer triangles.

In this case:

- **A** with `min_detail = 0.3` produced ~949K triangles, of which 6 were emitted as disconnected (orphan) facets — i.e. the mesh has a small number of triangles not connected to the main surface, plus a few normals pointing the wrong way. The resulting STL is not manifold.
- **B** with `min_detail = 0.2` produced ~2.13M triangles; all connected, manifold.

We don't have access to HueForge's tessellation algorithm and don't know the exact mechanism by which the coarser sampling produces orphan facets. By analogy to signal-processing aliasing: when the sampling rate (`1 / min_detail`) is too coarse relative to the spatial frequency of features in the source image, the tessellator may produce small localized artifacts rather than a clean continuous surface. The 6 disconnected facets in A appear to be such artifacts. This interpretation is inferred from the observed counts; the actual algorithm may differ.

## The Fix

[admesh](https://github.com/admesh/admesh) is a small C library and CLI for processing triangulated solid meshes, originally written in 1995–1996 and maintained as part of the Slic3r / PrusaSlicer ecosystem (the Arch AUR package is from that fork). It loads an STL, runs a configurable set of checks/repairs, and writes the result.

The single invocation that produced **C** from **A**:

```bash
admesh -fudvb bisonCouche_admesh_fix.stl bisonCouche_aliased.stl
```

The short flags:

| flag | long form | what it does |
|---|---|---|
| `-f` | `--fill-holes` | add facets to close unbounded edges |
| `-u` | `--remove-unconnected` | remove facets with zero neighbors |
| `-d` | `--normal-directions` | check and fix triangle winding (CW vs CCW) |
| `-v` | `--normal-values` | recompute and fix facet normal vectors |
| `-b NAME` | `--write-binary-stl=NAME` | write the result as a binary STL |

For the **A** input, admesh reported (relevant lines):

```
Facets with 1 disconnected edge  :     4
Facets with 2 disconnected edges :     2
Facets added           :     4
Facets reversed        :     4
Normals fixed          : 949305
```

i.e. 6 facets had at least one disconnected edge; admesh added 4 facets to bridge them, reversed 4 facets to repair winding, and recomputed normals on every facet (a no-op for the already-correct ones). For **B** (the already-clean detail-0.2 mesh), admesh reports 0 facets with disconnected edges, 0 facets added, 0 reversed — it leaves the manifold mesh effectively unchanged.

## Running the repro

Open `manifold_aliasing_test.groovy` in BowlerStudio and press Run. The script pulls each of the three STLs via the same `downloadSTL` factory used by production art-pipeline scripts, catches any exceptions so all three outcomes appear, and prints a summary.

Expected output: A reported as NOT_MANIFOLD, B and C loaded cleanly with their dimensions printed.

## Possible workflow integration

If BowlerStudio wanted to offer an optional recovery path for non-manifold inputs, `admesh`'s `--fill-holes --normal-directions --normal-values` pass is a candidate. It is small (single C library, AUR / Slic3r ecosystem), non-destructive on manifold input (a clean mesh passes through with the original triangle count and no modifications), and successfully repaired the A case here.

## Caching note (separate from the study, but worth knowing)

`downloadSTL.groovy` resolves a URL to a CSG in two steps:

```groovy
File foo = DownloadManager.download("0.1.0", url, 16L, "~/bin", fileName, fileName)
CSG geom = Vitamins.get(foo)
```

`DownloadManager.download(...)` writes the fetched STL to `~/bin/BowlerStudioInstall/0.1.0/<fileName>.stl` and performs no freshness check on subsequent calls — if the file exists at that path, it is returned as-is regardless of upstream changes. `Vitamins.get(File)` then parses (or returns a cached CSG for) that local file.

`Vitamins.clear()` (called at the start of ArtPieceSrc-style scripts) evicts only the in-memory `Vitamins` CSG cache. `DownloadManager`'s on-disk cache is independent and unaffected; the next `Vitamins.get(file)` re-parses the same cached bytes.

To test against an updated release asset, **you must delete** the cached file first:

```bash
rm ~/bin/BowlerStudioInstall/0.1.0/<fileName>.stl
```

Without this, every re-run re-parses the previously-downloaded bytes regardless of what's on the release.

## Tooling versions at time of study

- HueForge `v0.9.2.3` (Linux AppImage)
- BowlerStudio `5.1.0`
- admesh `0.98.5+r27+gd775906-2` (AUR / Slic3r fork)
