package com.google.common.reflect;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;

/**
 * Eagler web-target shadow of Guava {@code TypeCapture}. TeaVM returns the raw
 * superclass from {@code Class.getGenericSuperclass()}, so the real class
 * throws {@code IllegalArgumentException: ... isn't parameterized} for every
 * anonymous {@code TypeToken} subclass. DataFixerUpper has several of these
 * and builds one during client startup. Fall back to {@code Object} so class
 * loading succeeds; no generic argument is available in the browser.
 */
abstract class TypeCapture<T> {

    final Type capture() {
        Type superclass = this.getClass().getGenericSuperclass();
        if (superclass instanceof ParameterizedType parameterizedType) {
            Type[] typeArguments = parameterizedType.getActualTypeArguments();
            if (typeArguments.length == 1) {
                return typeArguments[0];
            }
        }
        return Object.class;
    }
}
