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

import org.springframework.expression.EvaluationException;
import org.springframework.expression.TypeLocator;
import org.springframework.expression.spel.SpelEvaluationException;
import org.springframework.expression.spel.SpelMessage;
import org.springframework.expression.spel.support.StandardTypeLocator;

/**
 * Type locator resolving only the types allowed by {@link SecuredResolver#isTypeAllowed(Class)}, for type references
 * ({@code T(...)}, {@code instanceof}) and array constructions. Any other type is reported as not found.
 */
public class SecuredTypeLocator implements TypeLocator {

    private final StandardTypeLocator delegate = new StandardTypeLocator();

    @Override
    public Class<?> findType(String typeName) throws EvaluationException {
        Class<?> type = delegate.findType(typeName);
        if (!SecuredResolver.getInstance().isTypeAllowed(type)) {
            throw new SpelEvaluationException(SpelMessage.TYPE_NOT_FOUND, typeName);
        }
        return type;
    }
}
