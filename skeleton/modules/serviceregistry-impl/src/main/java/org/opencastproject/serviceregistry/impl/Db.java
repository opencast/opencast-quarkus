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

package org.opencastproject.serviceregistry.impl;

import org.opencastproject.persistence.DBSession;

import jakarta.persistence.EntityManager;

/**
 * Checked-exception variants of the session seam. The old {@code DBSession} had {@code execChecked} and
 * {@code execTxChecked}; the shared seam of {@code persistence} does not, so the registry wraps the checked exception
 * in a runtime exception for the transaction and unwraps it again outside (the transaction is rolled back either way).
 */
final class Db {

  /** A function of the entity manager that may throw a checked exception. */
  @FunctionalInterface
  interface Fn<T, E extends Exception> {
    T apply(EntityManager em) throws E;
  }

  /** Like {@link Fn} without a result. */
  @FunctionalInterface
  interface Action<E extends Exception> {
    void accept(EntityManager em) throws E;
  }

  private static final class Wrapped extends RuntimeException {
    private static final long serialVersionUID = 1L;

    Wrapped(Exception cause) {
      super(cause);
    }
  }

  private Db() {
  }

  @SuppressWarnings("unchecked")
  static <T, E extends Exception> T execTx(DBSession db, Fn<T, E> fn) throws E {
    try {
      return db.execTx(em -> {
        try {
          return fn.apply(em);
        } catch (RuntimeException e) {
          throw e;
        } catch (Exception e) {
          throw new Wrapped(e);
        }
      });
    } catch (Wrapped w) {
      throw (E) w.getCause();
    }
  }

  static <E extends Exception> void runTx(DBSession db, Action<E> action) throws E {
    Db.<Void, E>execTx(db, em -> {
      action.accept(em);
      return null;
    });
  }

  @SuppressWarnings("unchecked")
  static <T, E extends Exception> T exec(DBSession db, Fn<T, E> fn) throws E {
    try {
      return db.exec(em -> {
        try {
          return fn.apply(em);
        } catch (RuntimeException e) {
          throw e;
        } catch (Exception e) {
          throw new Wrapped(e);
        }
      });
    } catch (Wrapped w) {
      throw (E) w.getCause();
    }
  }

  static <E extends Exception> void run(DBSession db, Action<E> action) throws E {
    Db.<Void, E>exec(db, em -> {
      action.accept(em);
      return null;
    });
  }
}
