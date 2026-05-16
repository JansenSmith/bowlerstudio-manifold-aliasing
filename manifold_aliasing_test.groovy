import com.neuronrobotics.bowlerstudio.scripting.ScriptingEngine
import eu.mihosoft.vrl.v3d.*

// =========================================================================
// A/B/C study: three HueForge STLs + admesh as a rescue tool
// =========================================================================
//
// See README.md for full context. Brief recap:
//
//   A) bisonCouche_aliased.stl       HueForge raw export, min_detail=0.3.
//                                    admesh -fudv reports 6 disconnected
//                                    facets, 4 wrongly-oriented normals.
//                                    Not manifold. BowlerStudio correctly
//                                    rejects it.
//
//   B) bisonCouche_Front_242x175.stl HueForge raw export, min_detail=0.2.
//                                    Same project as A, only this setting
//                                    changed. admesh reports 0 disconnected
//                                    facets. Manifold. Loads cleanly.
//
//   C) bisonCouche_admesh_fix.stl    admesh-repaired version of A. The
//                                    exact command:
//
//                                      admesh -fudvb \
//                                          bisonCouche_admesh_fix.stl \
//                                          bisonCouche_aliased.stl
//
//                                    Flags: -f fill-holes, -u remove-
//                                    unconnected, -d normal-directions,
//                                    -v normal-values, -b NAME write-
//                                    binary-stl. admesh added 4 facets,
//                                    reversed 4. Manifold. Loads cleanly.
//
// Press Run. The script fetches each STL via the same downloadSTL factory
// used by production art-pipeline scripts, catches A's exception so all
// three outcomes appear, and prints a summary.
//
// Expected: A reported as NOT_MANIFOLD, B and C loaded with their dimensions.
//
// Note on caching: downloadSTL.groovy resolves a URL via
//   File foo = DownloadManager.download("0.1.0", url, 16L, "~/bin", fileName, fileName)
//   CSG geom  = Vitamins.get(foo)
// DownloadManager writes the fetched STL to
//   ~/bin/BowlerStudioInstall/0.1.0/<fileName>.stl
// and performs no freshness check; if the file exists, it returns as-is.
// Vitamins.clear() evicts only the in-memory CSG cache; DownloadManager's
// on-disk cache is independent. To force a re-download against an updated
// release asset:
//   rm ~/bin/BowlerStudioInstall/0.1.0/<fileName>.stl
//
// =========================================================================

String releaseBase = "https://github.com/JansenSmith/ArtPieceSTLs/releases/download/1.0.0"

def testCases = [
	[label: "A (HF raw, min_detail=0.3, ALIASED)", filename: "bisonCouche_aliased.stl",       expect: "FAIL"],
	[label: "B (HF raw, min_detail=0.2, clean)",   filename: "bisonCouche_Front_242x175.stl", expect: "PASS"],
	[label: "C (admesh-repaired A: admesh -fudvb bisonCouche_admesh_fix.stl bisonCouche_aliased.stl)", filename: "bisonCouche_admesh_fix.stl", expect: "PASS"],
]

println ""
println "============================================================"
println "HueForge mesh-aliasing repro"
println "============================================================"
println ""

println "Clearing Vitamins cache (note: this does NOT clear downloadSTL's on-disk cache)"
Vitamins.clear()
println ""

def results = []

testCases.each { tc ->
	def url = "${releaseBase}/${tc.filename}"
	println "----- ${tc.label} -----"
	println "URL: ${url}"
	def outcome
	def detail = ""
	try {
		CSG piece = ScriptingEngine.gitScriptRun(
			"https://github.com/JansenSmith/downloadSTL.git",
			"downloadSTL.groovy",
			[url]
		)
		if (piece == null) {
			outcome = "FAIL (returned null)"
		} else {
			outcome = "PASS"
			detail = String.format("X=%.2fmm Y=%.2fmm Z=%.2fmm", piece.totalX, piece.totalY, piece.totalZ)
		}
	} catch (Exception e) {
		outcome = "FAIL (exception)"
		detail = e.getMessage()
	}
	def matches = outcome.startsWith(tc.expect) ? "as expected" : "UNEXPECTED -- expected ${tc.expect}"
	println "Outcome: ${outcome} (${matches})"
	if (detail) println "Detail:  ${detail}"
	println ""
	results << [label: tc.label, expected: tc.expect, actual: outcome, matches: matches]
}

println "============================================================"
println "SUMMARY"
println "============================================================"
results.each { r ->
	println String.format("  %-50s  expected=%s  actual=%s  (%s)", r.label, r.expected, r.actual, r.matches)
}
println ""
println "Expected: A fails (non-manifold), B and C pass."
println "C was produced from A via: admesh -fudvb bisonCouche_admesh_fix.stl bisonCouche_aliased.stl"
println "See README.md for full context."
