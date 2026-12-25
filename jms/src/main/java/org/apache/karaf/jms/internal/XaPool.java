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

import jakarta.jms.XAConnectionFactory;
import jakarta.transaction.TransactionManager;
import org.apache.activemq.jms.pool.PooledConnectionFactory;

/**
 * A pool whose sessions take part in the current transaction.
 */
interface XaPool {

    static XaPool create(TransactionManager transactionManager, String name, XAConnectionFactory connectionFactory) {
        // only one of them is usually installed, do not load the class of the other one
        if (transactionManager.getClass().getName().startsWith("com.atomikos.")) {
            return new AtomikosPool(transactionManager, name, connectionFactory);
        }
        if (transactionManager.getClass().getName().startsWith("org.apache.geronimo.")) {
            return new GeronimoPool(transactionManager, name, connectionFactory);
        }
        throw new IllegalStateException("The transaction manager " + transactionManager.getClass().getName() + " is not supported");
    }

    PooledConnectionFactory getConnectionFactory();

    /**
     * Start the recovery.
     */
    void start();

    void stop();

}
