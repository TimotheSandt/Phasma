package com.phasma.launcher.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.lang.reflect.Proxy

/**
 * Stand-in for a dependency the code under test must receive but never really uses
 * (DAO, DataStore…). Methods returning a `Flow` get an empty flow (so `val x = dao.observe()`
 * in an initializer works); any other call fails loudly instead of returning a fake value.
 */
inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        if (Flow::class.java.isAssignableFrom(method.returnType)) {
            emptyFlow<Any>()
        } else {
            throw UnsupportedOperationException("${T::class.simpleName}.${method.name} should not be called")
        }
    } as T
