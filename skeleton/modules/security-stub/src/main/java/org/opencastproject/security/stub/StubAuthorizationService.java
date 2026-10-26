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
package org.opencastproject.security.stub;

import static org.opencastproject.util.data.Tuple.tuple;

import org.opencastproject.mediapackage.Attachment;
import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageException;
import org.opencastproject.security.api.AccessControlList;
import org.opencastproject.security.api.AclScope;
import org.opencastproject.security.api.AuthorizationService;
import org.opencastproject.util.data.Tuple;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * The stub {@link AuthorizationService}: everybody may do everything. It does not read or write ACL attachments
 * (XACML) of media packages: every media package has the empty, global ACL and {@code setAcl} does not change the
 * media package. The real service (module {@code authorization-xacml}, jboss-xacml spike) replaces this bean.
 */
@ApplicationScoped
@DefaultBean
public class StubAuthorizationService implements AuthorizationService {

  @Override
  public boolean hasPermission(MediaPackage mp, String action) {
    return true;
  }

  @Override
  public boolean hasPermission(AccessControlList acl, String action) {
    return true;
  }

  @Override
  public Tuple<AccessControlList, AclScope> getActiveAcl(MediaPackage mp) {
    return tuple(new AccessControlList(), AclScope.Global);
  }

  @Override
  public Tuple<AccessControlList, AclScope> getAcl(MediaPackage mp, AclScope scope) {
    return tuple(new AccessControlList(), AclScope.Global);
  }

  @Override
  public Tuple<MediaPackage, Attachment> setAcl(MediaPackage mp, AclScope scope, AccessControlList acl)
          throws MediaPackageException {
    return tuple(mp, null);
  }

  @Override
  public MediaPackage removeAcl(MediaPackage mp, AclScope scope) {
    return mp;
  }
}
