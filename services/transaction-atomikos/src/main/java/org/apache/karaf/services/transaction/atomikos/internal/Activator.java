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
package org.apache.karaf.services.transaction.atomikos.internal;

import java.util.Collections;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import com.atomikos.icatch.config.UserTransactionServiceImp;
import com.atomikos.icatch.jta.TransactionSynchronizationRegistryImp;
import com.atomikos.icatch.jta.UserTransactionImp;
import com.atomikos.icatch.jta.UserTransactionManager;
import jakarta.transaction.TransactionManager;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.UserTransaction;

import org.apache.karaf.util.tracker.BaseActivator;
import org.apache.karaf.util.tracker.annotation.Managed;
import org.apache.karaf.util.tracker.annotation.ProvideService;
import org.apache.karaf.util.tracker.annotation.RequireService;
import org.apache.karaf.util.tracker.annotation.Services;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ManagedService;

/**
 * Registers the Atomikos transaction manager. The PID and the properties are the ones of Pax TransX.
 */
@Services(
        requires = @RequireService(ConfigurationAdmin.class),
        provides = {
                @ProvideService(TransactionManager.class),
                @ProvideService(TransactionSynchronizationRegistry.class),
                @ProvideService(UserTransaction.class)
        }
)
@Managed(Activator.PID)
public class Activator extends BaseActivator implements ManagedService {

    static final String PID = "org.ops4j.pax.transx.tm.atomikos";

    private static final String PREFIX = "com.atomikos.";

    private volatile UserTransactionServiceImp service;

    @Override
    protected void doStart() throws Exception {
        ensureStartupConfiguration(PID);

        Properties properties = new Properties();
        properties.putAll(toMap(getConfiguration()));

        // Atomikos loads its services and its default properties with the context class loader
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(getClass().getClassLoader());
        try {
            service = new UserTransactionServiceImp(properties);
            service.init();
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }

        UserTransactionManager transactionManager = new UserTransactionManager();
        transactionManager.setStartupTransactionService(false);
        transactionManager.init();
        register(TransactionManager.class, transactionManager);
        register(UserTransaction.class, new UserTransactionImp());
        register(TransactionSynchronizationRegistry.class, new TransactionSynchronizationRegistryImp());
    }

    @Override
    protected void doStop() {
        super.doStop();
        UserTransactionServiceImp current = service;
        service = null;
        if (current != null) {
            // waits for the active transactions
            current.shutdown(false);
        }
    }

    @Override
    public void updated(Dictionary<String, ?> properties) {
        // restarting breaks the active transactions, ignore the other properties (such as the file name)
        if (getConfiguration() == null || !toMap(getConfiguration()).equals(toMap(properties))) {
            super.updated(properties);
        }
    }

    private static Map<String, String> toMap(Dictionary<String, ?> properties) {
        Map<String, String> map = new HashMap<>();
        if (properties != null) {
            for (String key : Collections.list(properties.keys())) {
                if (key.startsWith(PREFIX)) {
                    map.put(key, properties.get(key).toString());
                }
            }
        }
        return map;
    }

}
