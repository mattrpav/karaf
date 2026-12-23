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

import java.util.Dictionary;
import java.util.HashMap;
import java.util.Map;

import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.service.cm.ConfigurationException;
import org.osgi.service.cm.ManagedServiceFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates a connection factory for each configuration.
 */
public class ConnectionFactoryManager implements ManagedServiceFactory {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConnectionFactoryManager.class);

    private final BundleContext bundleContext;
    private final boolean legacy;
    private final Map<String, ConnectionFactoryRegistration> registrations = new HashMap<>();

    public ConnectionFactoryManager(BundleContext bundleContext, boolean legacy) {
        this.bundleContext = bundleContext;
        this.legacy = legacy;
    }

    @Override
    public String getName() {
        return "Karaf JMS ConnectionFactory Manager";
    }

    @Override
    public synchronized void updated(String pid, Dictionary<String, ?> properties) throws ConfigurationException {
        deleted(pid);
        if (legacy) {
            LOGGER.warn("The configuration {} is deprecated, use {} instead of {}", pid, JmsServiceImpl.FACTORY_PID, JmsServiceImpl.LEGACY_FACTORY_PID);
        }
        try {
            ConnectionFactoryRegistration registration = new ConnectionFactoryRegistration(bundleContext, new FactoryConfiguration(properties));
            registrations.put(pid, registration);
            registration.open();
        } catch (InvalidSyntaxException e) {
            throw new ConfigurationException("type", "Invalid type", e);
        }
    }

    @Override
    public synchronized void deleted(String pid) {
        ConnectionFactoryRegistration registration = registrations.remove(pid);
        if (registration != null) {
            registration.close();
        }
    }

    public synchronized void destroy() {
        registrations.values().forEach(ConnectionFactoryRegistration::close);
        registrations.clear();
    }

}
