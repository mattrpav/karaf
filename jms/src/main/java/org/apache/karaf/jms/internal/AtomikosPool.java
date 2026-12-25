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

import javax.transaction.xa.XAException;
import javax.transaction.xa.XAResource;
import javax.transaction.xa.Xid;

import com.atomikos.datasource.xa.XATransactionalResource;
import com.atomikos.icatch.config.Configuration;
import jakarta.jms.Connection;
import jakarta.jms.JMSException;
import jakarta.jms.XAConnection;
import jakarta.jms.XAConnectionFactory;
import jakarta.transaction.TransactionManager;
import org.apache.activemq.jms.pool.ConnectionPool;
import org.apache.activemq.jms.pool.PooledConnectionFactory;
import org.apache.activemq.jms.pool.PooledSession;
import org.apache.activemq.jms.pool.XaConnectionPool;
import org.apache.activemq.jms.pool.XaPooledConnectionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Registers the connection factory with Atomikos, which only accepts the resources that it can recover.
 */
class AtomikosPool implements XaPool {

    private static final Logger LOGGER = LoggerFactory.getLogger(AtomikosPool.class);

    private final XaPooledConnectionFactory pool;
    private final RecoverableConnection resource;

    AtomikosPool(TransactionManager transactionManager, String name, XAConnectionFactory connectionFactory) {
        resource = new RecoverableConnection(name, connectionFactory);
        pool = new XaPooledConnectionFactory() {
            @Override
            protected ConnectionPool createConnectionPool(Connection connection) {
                return new XaConnectionPool(connection, transactionManager) {
                    @Override
                    protected XAResource createXaResource(PooledSession session) throws JMSException {
                        return new SessionResource(resource, super.createXaResource(session));
                    }
                };
            }
        };
        pool.setTransactionManager(transactionManager);
        pool.setConnectionFactory(connectionFactory);
    }

    @Override
    public PooledConnectionFactory getConnectionFactory() {
        return pool;
    }

    @Override
    public void start() {
        Configuration.addResource(resource);
    }

    @Override
    public void stop() {
        if (Configuration.getResource(resource.getName()) == resource) {
            Configuration.removeResource(resource.getName());
        }
        resource.closeConnection();
    }

    /**
     * Atomikos keeps the connection open for the recovery.
     */
    private static class RecoverableConnection extends XATransactionalResource {

        private final XAConnectionFactory connectionFactory;
        private XAConnection connection;
        private boolean stopped;

        RecoverableConnection(String name, XAConnectionFactory connectionFactory) {
            super(name);
            this.connectionFactory = connectionFactory;
        }

        @Override
        protected XAResource refreshXAConnection() {
            closeCurrent();
            XAConnection created = null;
            try {
                created = connectionFactory.createXAConnection();
                XAResource xaResource = created.createXASession().getXAResource();
                synchronized (this) {
                    if (!stopped) {
                        connection = created;
                        return xaResource;
                    }
                }
                close(created);
            } catch (JMSException e) {
                LOGGER.warn("Can't connect {} for the recovery, Atomikos tries it again", getName(), e);
                close(created);
            }
            return null;
        }

        @Override
        public boolean usesXAResource(XAResource xaResource) {
            return xaResource instanceof SessionResource && ((SessionResource) xaResource).owner == this;
        }

        void closeConnection() {
            synchronized (this) {
                stopped = true;
            }
            closeCurrent();
        }

        private void closeCurrent() {
            XAConnection current;
            synchronized (this) {
                current = connection;
                connection = null;
            }
            close(current);
        }

        private static void close(XAConnection connection) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (JMSException e) {
                    LOGGER.debug("Error closing the recovery connection", e);
                }
            }
        }
    }

    /**
     * Each session is a branch of its own. Atomikos does not accept a second session in a transaction
     * if the sessions say that they belong to the same broker.
     */
    private static class SessionResource implements XAResource {

        private final RecoverableConnection owner;
        private final XAResource delegate;

        SessionResource(RecoverableConnection owner, XAResource delegate) {
            this.owner = owner;
            this.delegate = delegate;
        }

        @Override
        public boolean isSameRM(XAResource other) {
            return other == this;
        }

        @Override
        public void start(Xid xid, int flags) throws XAException {
            delegate.start(xid, flags);
        }

        @Override
        public void end(Xid xid, int flags) throws XAException {
            delegate.end(xid, flags);
        }

        @Override
        public int prepare(Xid xid) throws XAException {
            return delegate.prepare(xid);
        }

        @Override
        public void commit(Xid xid, boolean onePhase) throws XAException {
            delegate.commit(xid, onePhase);
        }

        @Override
        public void rollback(Xid xid) throws XAException {
            delegate.rollback(xid);
        }

        @Override
        public void forget(Xid xid) throws XAException {
            delegate.forget(xid);
        }

        @Override
        public Xid[] recover(int flag) throws XAException {
            return delegate.recover(flag);
        }

        @Override
        public int getTransactionTimeout() throws XAException {
            return delegate.getTransactionTimeout();
        }

        @Override
        public boolean setTransactionTimeout(int seconds) throws XAException {
            return delegate.setTransactionTimeout(seconds);
        }
    }

}
