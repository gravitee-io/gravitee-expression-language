/*
 * Copyright © 2015 The Gravitee team (http://gravitee.io)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.gravitee.el.spel.context;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.springframework.expression.spel.support.DataBindingPropertyAccessor;
import org.springframework.expression.spel.support.ReflectivePropertyAccessor;

/**
 * Read-only property accessor reproducing the rules of {@link DataBindingPropertyAccessor#forReadOnlyAccess()} (its constructor
 * is private), with members restricted: a static method read as a property must be whitelisted, a method read by its plain name must
 * be a record component accessor or whitelisted, and a static field must be declared by an allowed type and hold a value type (see
 * {@link SecuredResolver#isValueTypeAllowed(Class)}).
 */
public class SecuredPropertyAccessor extends ReflectivePropertyAccessor {

    public SecuredPropertyAccessor() {
        super(false);
    }

    @Override
    protected boolean isCandidateForProperty(Method method, Class<?> targetClass) {
        Class<?> declaringClass = method.getDeclaringClass();
        if (declaringClass == Object.class || declaringClass == Class.class || ClassLoader.class.isAssignableFrom(targetClass)) {
            return false;
        }
        return !Modifier.isStatic(method.getModifiers()) || SecuredResolver.getInstance().isMethodAllowed(method);
    }

    /**
     * Keeps the {@code getX}/{@code isX} getters; a method read by its plain name must be a record component accessor or a whitelisted
     * method.
     */
    @Override
    protected Method findGetterForProperty(String propertyName, Class<?> clazz, boolean mustBeStatic) {
        Method method = super.findGetterForProperty(propertyName, clazz, mustBeStatic);
        if (method != null && method.getName().equals(propertyName) && !isPlainNameAllowed(method, clazz)) {
            return null;
        }
        return method;
    }

    private static boolean isPlainNameAllowed(Method method, Class<?> clazz) {
        if (clazz.isRecord() && Arrays.stream(clazz.getRecordComponents()).anyMatch(component -> component.getAccessor().equals(method))) {
            return true;
        }
        return Arrays
            .stream(SecuredResolver.getInstance().getMethods(clazz))
            .anyMatch(allowed -> allowed.getName().equals(method.getName()) && allowed.getParameterCount() == 0);
    }

    @Override
    protected Field findField(String name, Class<?> clazz, boolean mustBeStatic) {
        Field field = super.findField(name, clazz, mustBeStatic);
        if (field != null && Modifier.isStatic(field.getModifiers()) && !isStaticFieldAllowed(field)) {
            return null;
        }
        return field;
    }

    private static boolean isStaticFieldAllowed(Field field) {
        SecuredResolver securedResolver = SecuredResolver.getInstance();
        return securedResolver.isTypeAllowed(field.getDeclaringClass()) && securedResolver.isValueTypeAllowed(field.getType());
    }
}
