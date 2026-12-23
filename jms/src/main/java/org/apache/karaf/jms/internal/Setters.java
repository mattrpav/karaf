/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.karaf.jms.internal;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sets the properties of a bean from strings.
 */
final class Setters {

    private static final Logger LOGGER = LoggerFactory.getLogger(Setters.class);

    private Setters() {
    }

    static void apply(Object bean, Map<String, String> properties) throws Exception {
        for (Map.Entry<String, String> property : properties.entrySet()) {
            if (!apply(bean, property.getKey(), property.getValue())) {
                LOGGER.warn("{} has no property {}, it is ignored", bean.getClass().getName(), property.getKey());
            }
        }
    }

    private static boolean apply(Object bean, String name, String value) throws Exception {
        if (name.isEmpty()) {
            return false;
        }
        String setter = "set" + Character.toUpperCase(name.charAt(0)) + name.substring(1);
        for (Method method : bean.getClass().getMethods()) {
            if (method.getName().equals(setter) && method.getParameterCount() == 1 && isSupported(method.getParameterTypes()[0])) {
                try {
                    method.invoke(bean, convert(name, value, method.getParameterTypes()[0]));
                } catch (InvocationTargetException e) {
                    throw new IllegalArgumentException("Invalid value for the property " + name, e.getCause());
                }
                return true;
            }
        }
        return false;
    }

    private static boolean isSupported(Class<?> type) {
        return type == String.class || type == int.class || type == Integer.class || type == long.class || type == Long.class
                || type == boolean.class || type == Boolean.class;
    }

    private static Object convert(String name, String value, Class<?> type) {
        try {
            if (type == int.class || type == Integer.class) {
                return Integer.valueOf(value.trim());
            } else if (type == long.class || type == Long.class) {
                return Long.valueOf(value.trim());
            } else if (type == boolean.class || type == Boolean.class) {
                return Boolean.valueOf(value.trim());
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The property " + name + " must be a number", e);
        }
    }

}
