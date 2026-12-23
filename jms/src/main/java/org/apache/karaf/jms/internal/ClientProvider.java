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

import java.util.HashMap;
import java.util.Map;

import jakarta.jms.ConnectionFactory;
import jakarta.jms.XAConnectionFactory;
import org.apache.karaf.jms.ConnectionFactoryProvider;
import org.osgi.framework.Bundle;

/**
 * Creates the connection factories of ActiveMQ or Artemis with the classes of the client bundle.
 */
class ClientProvider implements ConnectionFactoryProvider {

    enum Client {

        ACTIVEMQ("activemq", "org.apache.activemq", "ActiveMQConnectionFactory", "ActiveMQXAConnectionFactory",
                "brokerURL", "userName", Map.of("xaAckMode", "1")),
        ARTEMIS("artemis", "org.apache.activemq.artemis.jms.client", "ActiveMQJMSConnectionFactory", "ActiveMQXAConnectionFactory",
                null, "user", Map.of());

        final String type;
        final String packageName;
        private final String factory;
        private final String xaFactory;
        // null if the URL is the argument of the constructor
        private final String url;
        private final String user;
        private final Map<String, String> xaDefaults;

        Client(String type, String packageName, String factory, String xaFactory, String url, String user, Map<String, String> xaDefaults) {
            this.type = type;
            this.packageName = packageName;
            this.factory = factory;
            this.xaFactory = xaFactory;
            this.url = url;
            this.user = user;
            this.xaDefaults = xaDefaults;
        }
    }

    private final Client client;
    private final Bundle bundle;

    ClientProvider(Client client, Bundle bundle) {
        this.client = client;
        this.bundle = bundle;
    }

    @Override
    public ConnectionFactory createConnectionFactory(Map<String, String> properties) throws Exception {
        return create(ConnectionFactory.class, client.factory, properties);
    }

    @Override
    public XAConnectionFactory createXAConnectionFactory(Map<String, String> properties) throws Exception {
        Map<String, String> all = new HashMap<>(client.xaDefaults);
        all.putAll(properties);
        return create(XAConnectionFactory.class, client.xaFactory, all);
    }

    private <T> T create(Class<T> type, String className, Map<String, String> properties) throws Exception {
        Class<?> factoryClass = bundle.loadClass(client.packageName + "." + className);
        if (!type.isAssignableFrom(factoryClass)) {
            throw new IllegalStateException(bundle.getSymbolicName() + " does not use the same jakarta.jms package");
        }
        Map<String, String> remaining = new HashMap<>(properties);
        String url = remaining.remove(URL);
        rename(remaining, USER, client.user);
        Object factory;
        if (url == null) {
            factory = factoryClass.getConstructor().newInstance();
        } else if (client.url == null) {
            factory = factoryClass.getConstructor(String.class).newInstance(url);
        } else {
            factory = factoryClass.getConstructor().newInstance();
            Setters.apply(factory, Map.of(client.url, url));
        }
        Setters.apply(factory, remaining);
        return type.cast(factory);
    }

    private static void rename(Map<String, String> properties, String from, String to) {
        String value = properties.remove(from);
        if (value != null) {
            properties.put(to, value);
        }
    }

}
