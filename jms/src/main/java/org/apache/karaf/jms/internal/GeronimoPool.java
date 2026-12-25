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

import jakarta.jms.ConnectionFactory;
import jakarta.jms.XAConnectionFactory;
import jakarta.transaction.TransactionManager;
import org.apache.activemq.jms.pool.GenericResourceManager;
import org.apache.activemq.jms.pool.JcaPooledConnectionFactory;
import org.apache.activemq.jms.pool.PooledConnectionFactory;
import org.apache.geronimo.transaction.manager.RecoverableTransactionManager;

/**
 * Names the resources, the Geronimo transaction manager needs it for the recovery.
 */
class GeronimoPool implements XaPool {

    private final RecoverableTransactionManager transactionManager;
    private final String name;
    private final JcaPooledConnectionFactory pool = new JcaPooledConnectionFactory();
    private final Thread recovery;
    private volatile boolean stopped;

    GeronimoPool(TransactionManager transactionManager, String name, XAConnectionFactory connectionFactory) {
        this.transactionManager = (RecoverableTransactionManager) transactionManager;
        this.name = name;
        pool.setName(name);
        pool.setTransactionManager(transactionManager);
        pool.setConnectionFactory(connectionFactory);

        GenericResourceManager resourceManager = new GenericResourceManager();
        resourceManager.setResourceName(name);
        resourceManager.setTransactionManager(transactionManager);
        resourceManager.setConnectionFactory((ConnectionFactory) connectionFactory);
        // connects to the broker, which can block
        recovery = new Thread(() -> {
            resourceManager.recoverResource();
            if (stopped) {
                unregister();
            }
        }, "JMS recovery " + name);
        recovery.setDaemon(true);
    }

    @Override
    public PooledConnectionFactory getConnectionFactory() {
        return pool;
    }

    @Override
    public void start() {
        recovery.start();
    }

    @Override
    public void stop() {
        stopped = true;
        recovery.interrupt();
        unregister();
    }

    private void unregister() {
        transactionManager.unregisterNamedXAResourceFactory(name);
    }

}
