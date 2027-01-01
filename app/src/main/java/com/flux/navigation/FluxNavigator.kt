package com.flux.navigation

import android.net.Uri
import androidx.core.net.toUri
import android.os.Bundle
import androidx.navigation3.runtime.NavKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class FluxRoute(val path: String, val id: String = UUID.randomUUID().toString()) : NavKey

class FluxNavigator(private val stack: MutableList<NavKey>, private val results: Bundle) {
    private val backActions = mutableMapOf<String, () -> Unit>()
    private val current get() = stack.lastOrNull() as? FluxRoute
    val currentRoute: String get() = current?.path.orEmpty()

    fun navigate(path: String, configure: NavigationOptions.() -> Unit = {}) {
        val options = NavigationOptions().apply(configure)
        val targetIndex = stack.indexOfLast { (it as FluxRoute).path == options.target }
        if (targetIndex >= 0) {
            val retained = targetIndex + if (options.inclusive) 0 else 1
            while (stack.size > retained) removeTop()
        }
        if (!options.launchSingleTop || (currentRoute != path)) stack.add(FluxRoute(path))
    }

    internal fun registerBackAction(id: String, action: () -> Unit) {
        backActions[id] = action
    }

    internal fun unregisterBackAction(id: String) {
        backActions.remove(id)
    }

    fun handleBack() {
        val action = current?.id?.let(backActions::get)
        if (action != null) action() else popBackStack()
    }

    fun popBackStack(): Boolean {
        if (stack.size <= 1) return false
        removeTop()
        return true
    }

    fun navigateUp(): Boolean = popBackStack()

    fun setResult(name: String, value: String?) {
        val routeId = current?.id ?: return
        results.putString("$routeId:$name", value)
    }

    fun result(name: String, fromPrevious: Boolean = false): String? {
        val route = if (fromPrevious) stack.getOrNull(stack.lastIndex - 1) as? FluxRoute else current
        val routeId = route?.id ?: return null
        return results.getString("$routeId:$name")
    }

    private fun removeTop() {
        val route = stack.removeAt(stack.lastIndex) as FluxRoute
        results.keySet().filter { it.startsWith("${route.id}:") }.forEach { results.remove(it) }
    }
}

class NavigationOptions {
    var launchSingleTop = false
    internal var target: String? = null
    internal var inclusive = false

    fun popUpTo(path: String, configure: PopOptions.() -> Unit = {}) {
        target = path
        inclusive = PopOptions().apply(configure).inclusive
    }
}

class PopOptions {
    var inclusive = false
}

internal class RouteArguments private constructor(private val values: Map<String, String>) {
    fun optional(name: String) = values[name]
    fun long(name: String) = values[name]?.toLongOrNull() ?: 0L

    companion object {
        fun match(pattern: String, route: String): RouteArguments? {
            val expected = pattern.substringBefore('?').split('/')
            val actual = route.substringBefore('?').split('/')
            if (expected.size != actual.size) return null
            val values = mutableMapOf<String, String>()
            expected.zip(actual).forEach { [segment, value] ->
                if (segment.startsWith('{')) values[segment.trim('{', '}')] = Uri.decode(value)
                else if (segment != value) return null
            }
            val uri = "flux://navigation/$route".toUri()
            pattern.substringAfter('?', "").split('&').filter { '=' in it }.forEach { parameter ->
                uri.getQueryParameter(parameter.substringBefore('='))?.let {
                    values[parameter.substringAfter('=').trim('{', '}')] = it
                }
            }
            return RouteArguments(values)
        }
    }
}


private data class BackActionOwner(val navigator: FluxNavigator, val route: FluxRoute)

private val LocalBackActionOwner = staticCompositionLocalOf<BackActionOwner?> { null }

@Composable
internal fun ProvideBackActionOwner(
    navigator: FluxNavigator,
    route: FluxRoute,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBackActionOwner provides BackActionOwner(navigator, route)) {
        content()
    }
}

/** Allows NavDisplay to animate back gestures while a destination handles its own exit. */
@Composable
fun NavigationExitHandler(onBack: () -> Unit) {
    val owner = checkNotNull(LocalBackActionOwner.current)
    val currentAction = rememberUpdatedState(onBack)
    DisposableEffect(owner) {
        owner.navigator.registerBackAction(owner.route.id) { currentAction.value() }
        onDispose { owner.navigator.unregisterBackAction(owner.route.id) }
    }
}
