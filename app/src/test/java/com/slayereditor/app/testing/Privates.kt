package com.slayereditor.app.testing

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Reaches private members for tests of logic the app keeps private (a parser, an
 * escaper, a validator), so the production code stays as it is. A renamed member fails
 * the test with "no method ...", which is the cue to update it.
 */
object Privates {
    fun method(cls: Class<*>, name: String, argc: Int): Method =
        generateSequence(cls) { it.superclass }
            .flatMap { it.declaredMethods.asSequence() }
            .firstOrNull { it.name == name && it.parameterCount == argc && !it.isSynthetic }
            ?.apply { isAccessible = true }
            ?: error("no method $name with $argc parameters in ${cls.name}")

    fun call(target: Any, name: String, vararg args: Any?): Any? =
        invoke(method(target.javaClass, name, args.size), target, args)

    /** A private top-level function: [fileClass] is the file's class, e.g. "com.x.FooKt". */
    fun callStatic(fileClass: String, name: String, vararg args: Any?): Any? =
        invoke(method(Class.forName(fileClass), name, args.size), null, args)

    fun get(target: Any, name: String): Any? = field(target.javaClass, name).get(target)

    fun set(target: Any, name: String, value: Any?) = field(target.javaClass, name).set(target, value)

    /** An instance made without running any constructor (for calling pure private helpers). */
    fun <T> blank(cls: Class<T>): T {
        val unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null)
        @Suppress("UNCHECKED_CAST")
        return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, cls) as T
    }

    private fun field(cls: Class<*>, name: String) =
        generateSequence(cls) { it.superclass }
            .mapNotNull { c -> c.declaredFields.firstOrNull { it.name == name } }
            .firstOrNull()?.apply { isAccessible = true }
            ?: error("no field $name in ${cls.name}")

    private fun invoke(m: Method, target: Any?, args: Array<out Any?>): Any? = try {
        m.invoke(target, *args)
    } catch (e: InvocationTargetException) {
        throw e.targetException
    }
}
