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

import java.util.TreeMap;

import jakarta.jms.ConnectionFactory;
import jakarta.transaction.TransactionManager;
import org.apache.activemq.jms.pool.PooledConnectionFactory;
import org.apache.karaf.jms.ConnectionFactoryProvider;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.util.tracker.ServiceTracker;
import org.osgi.util.tracker.ServiceTrackerCustomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Registers a connection factory as long as its provider, and the transaction manager for XA, are available.
 */
class ConnectionFactoryRegistration {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConnectionFactoryRegistration.class);

    private final BundleContext bundleContext;
    private final FactoryConfiguration configuration;
    private final Dependency<ConnectionFactoryProvider> provider;
    // null without XA
    private final Dependency<TransactionManager> transactionManager;

    // what the current connection factory has been created with
    private ConnectionFactoryProvider currentProvider;
    private TransactionManager currentTransactionManager;
    private ServiceRegistration<ConnectionFactory> registration;
    private PooledConnectionFactory pool;
    private XaPool xaPool;
    private boolean closed;

    ConnectionFactoryRegistration(BundleContext bundleContext, FactoryConfiguration configuration) throws InvalidSyntaxException {
        this.bundleContext = bundleContext;
        this.configuration = configuration;
        provider = new Dependency<>(String.format("(&(objectClass=%s)(%s=%s))", ConnectionFactoryProvider.class.getName(),
                ConnectionFactoryProvider.TYPE, JmsServiceImpl.escapeFilterValue(configuration.getType().toLowerCase())));
        transactionManager = configuration.isXa() ? new Dependency<>("(objectClass=" + TransactionManager.class.getName() + ")") : null;
    }

    void open() {
        if (transactionManager != null) {
            transactionManager.open();
        }
        provider.open();
        if (provider.get() == null) {
            LOGGER.info("The JMS connection factory {} waits for the {} client", configuration.getName(), configuration.getType());
        }
        if (transactionManager != null && transactionManager.get() == null) {
            LOGGER.info("The JMS connection factory {} waits for a transaction manager", configuration.getName());
        }
    }

    void close() {
        synchronized (this) {
            closed = true;
            destroy();
        }
        provider.close();
        if (transactionManager != null) {
            transactionManager.close();
        }
    }

    private synchronized void update() {
        ConnectionFactoryProvider newProvider = provider.get();
        TransactionManager newTransactionManager = transactionManager == null ? null : transactionManager.get();
        if (closed || (newProvider == currentProvider && newTransactionManager == currentTransactionManager)) {
            return;
        }
        destroy();
        // a failure is not tried again with the same services
        currentProvider = newProvider;
        currentTransactionManager = newTransactionManager;
        if (newProvider == null || (transactionManager != null && newTransactionManager == null)) {
            return;
        }
        try {
            ConnectionFactory factory = create();
            registration = bundleContext.registerService(ConnectionFactory.class, factory, configuration.getServiceProperties());
        } catch (Exception | LinkageError e) {
            LOGGER.error("Can't create the JMS connection factory {}", configuration.getName(), e);
            destroy();
        }
    }

    private ConnectionFactory create() throws Exception {
        if (configuration.getPool() == null) {
            return currentProvider.createConnectionFactory(configuration.getProviderProperties());
        }
        if (!configuration.getPool().equals(FactoryConfiguration.POOL)) {
            LOGGER.warn("The JMS connection factory {} uses the pool {} instead of {}", configuration.getName(),
                    FactoryConfiguration.POOL, configuration.getPool());
        }
        if (configuration.isXa()) {
            xaPool = XaPool.create(currentTransactionManager, configuration.getName(),
                    currentProvider.createXAConnectionFactory(configuration.getProviderProperties()));
            pool = xaPool.getConnectionFactory();
        } else {
            pool = new PooledConnectionFactory();
            pool.setConnectionFactory(currentProvider.createConnectionFactory(configuration.getProviderProperties()));
        }
        Setters.apply(pool, configuration.getPoolProperties());
        pool.start();
        if (xaPool != null) {
            xaPool.start();
        }
        return pool;
    }

    private void destroy() {
        if (registration != null) {
            try {
                registration.unregister();
            } catch (IllegalStateException e) {
                // already unregistered
            }
            registration = null;
        }
        if (xaPool != null) {
            xaPool.stop();
            xaPool = null;
        }
        if (pool != null) {
            pool.stop();
            pool = null;
        }
    }

    /**
     * The best service for a filter.
     */
    private class Dependency<T> implements ServiceTrackerCustomizer<T, T> {

        private final TreeMap<ServiceReference<T>, T> services = new TreeMap<>();
        private final ServiceTracker<T, T> tracker;

        Dependency(String filter) throws InvalidSyntaxException {
            tracker = new ServiceTracker<>(bundleContext, bundleContext.createFilter(filter), this);
        }

        void open() {
            tracker.open();
        }

        void close() {
            tracker.close();
        }

        T get() {
            synchronized (services) {
                return services.isEmpty() ? null : services.lastEntry().getValue();
            }
        }

        @Override
        public T addingService(ServiceReference<T> reference) {
            T service = bundleContext.getService(reference);
            if (service != null) {
                synchronized (services) {
                    services.put(reference, service);
                }
                update();
            }
            return service;
        }

        @Override
        public void modifiedService(ServiceReference<T> reference, T service) {
        }

        @Override
        public void removedService(ServiceReference<T> reference, T service) {
            synchronized (services) {
                services.remove(reference);
            }
            update();
            bundleContext.ungetService(reference);
        }
    }

}
