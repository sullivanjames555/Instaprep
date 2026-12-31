package com.instaprep.app
import com.instaprep.app.data.StarterPack3
import com.instaprep.app.importer.RecipeParser
import kotlinx.coroutines.runBlocking
import org.junit.Test
class PackReadTest {
    @Test fun read() = runBlocking {
        val out = StringBuilder()
        for ((url, _) in StarterPack3.links) {
            try {
                val r = RecipeParser.fromUrl(url).draft
                out.append("# ${r.title.replace("|", " ")}|${r.servings}|${r.calories ?: ""}|${r.protein ?: ""}|${r.carbs ?: ""}|${r.fat ?: ""}\n")
                r.ingredients.forEach { out.append(it.replace("\n", " ")).append("\n") }
            } catch (e: Exception) { println("failed $url: ${e.message}") ; out.append("! $url ${e.message}\n") }
            Thread.sleep(1500)
        }
        java.io.File("/tmp/pack.txt").writeText(out.toString())
    }
}
