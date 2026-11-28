package style.detekt

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtProperty

class ExplicitPropertyType(config: Config) : Rule(
    config = config,
    description = "Class, object, interface and file level properties declare their type.",
) {

    @Configuration("Skip `const val` declarations")
    private val ignoreConstants: Boolean by config(true)

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)

        val skipped = property.isLocal || property.typeReference != null
        val constant = ignoreConstants && property.hasModifier(KtTokens.CONST_KEYWORD)

        if (skipped || constant) {
            return
        }

        val element = property.nameIdentifier ?: property

        report(Finding(Entity.from(element), "Property `${property.name}` has no declared type."))
    }
}
