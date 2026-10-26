/*
 * Licensed to The Apereo Foundation under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 *
 * The Apereo Foundation licenses this file to you under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License
 * at:
 *
 *   http://opensource.org/licenses/ecl2.txt
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.  See the
 * License for the specific language governing permissions and limitations under
 * the License.
 *
 */

package org.opencastproject.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManagerFactory;

@ApplicationScoped
public class DBSessionFactoryImpl implements DBSessionFactory {
  private static final Logger logger = LoggerFactory.getLogger(DBSessionFactoryImpl.class);

  private int maxTransactionRetries = DEFAULT_MAX_TRANSACTION_RETRIES;
  public static final int DEFAULT_MAX_TRANSACTION_RETRIES = 5;

  /**
   * Configuration of the session factory. The former key {@code transaction.retries.max} of
   * {@code org.opencastproject.db.DBSessionFactoryImpl.cfg} is now {@code opencast.db.transaction-retries-max}.
   */
  @ConfigMapping(prefix = "opencast.db")
  public interface Config {
    /** Maximum number of retries of a transaction that fails with a transaction (rollback) exception. */
    @WithDefault("" + DEFAULT_MAX_TRANSACTION_RETRIES)
    int transactionRetriesMax();
  }

  @Inject
  Config config;

  @PostConstruct
  void activate() {
    logger.info("Activate DB session factory");
    maxTransactionRetries = config.transactionRetriesMax();
  }

  @Override
  public DBSession createSession(EntityManagerFactory emf) {
    return createSession(emf, maxTransactionRetries);
  }

  public DBSession createSession(EntityManagerFactory emf, int maxTransactionRetries) {
    var db = new DBSessionImpl(emf);
    db.setMaxTransactionRetries(maxTransactionRetries);
    return db;
  }

  public int getMaxTransactionRetries() {
    return maxTransactionRetries;
  }

  public void setMaxTransactionRetries(int maxTransactionRetries) {
    this.maxTransactionRetries = maxTransactionRetries;
  }
}
