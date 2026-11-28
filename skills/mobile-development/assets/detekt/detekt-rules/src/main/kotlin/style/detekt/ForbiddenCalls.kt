package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression

class ForbiddenCalls(config: Config) : Rule(
    config = config,
    description = "Calls that have a project replacement.",
) {

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        val name = expression.calleeName ?: return
        val reason = REPLACEMENTS[name] ?: return

        report(Finding(Entity.from(expression), "`$name`: $reason"))
    }

    private companion object {
        const val COLLECTIONS: String = "use buildList / buildMap / buildSet or collection operators."

        val REPLACEMENTS: Map<String, String> = mapOf(
            "runCatching" to "use runCatchingSafe, runCatching swallows CancellationException.",
            "mapCatching" to "use runCatchingSafe, mapCatching swallows CancellationException.",
            "recoverCatching" to "use runCatchingSafe, recoverCatching swallows CancellationException.",
            "currentTimeMillis" to "use Clock.System.now() and Instant / Duration arithmetic.",
            "nanoTime" to "use TimeSource.Monotonic.markNow() and Duration.",
            "ArrayList" to COLLECTIONS,
            "HashMap" to COLLECTIONS,
            "HashSet" to COLLECTIONS,
            "LinkedHashMap" to COLLECTIONS,
            "LinkedHashSet" to COLLECTIONS,
        )
    }
}
