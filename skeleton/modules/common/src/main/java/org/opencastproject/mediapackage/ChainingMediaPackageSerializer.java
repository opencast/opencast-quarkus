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
package org.opencastproject.mediapackage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import io.quarkus.arc.Arc;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;

/**
 * This class was created to allow more than one {@link MediaPackageSerializer} to be applied to the same
 * {@link MediaPackage}. For example if you enabled a redirect serializer to move urls from an old server to a new one
 * and a stream security serializer then the urls could be redirected and then signed.
 */
@ApplicationScoped
@Alternative
@Priority(ChainingMediaPackageSerializer.SERVICE_RANKING)
public class ChainingMediaPackageSerializer implements MediaPackageSerializer {

  /** The logging facility */
  private static final Logger logger = LoggerFactory.getLogger(ChainingMediaPackageSerializer.class);

  /** List of serializers ordered by their ranking */
  private List<MediaPackageSerializer> serializers = new ArrayList<MediaPackageSerializer>();

  /** This serializer should never be chained again and zero as a neutral ranking therefore seems to be appropriate */
  public static final int RANKING = 0;

  /**
   * The priority of this bean: wherever a single {@link MediaPackageSerializer} is injected, this chain is selected
   * (OSGi: service ranking 1000).
   */
  public static final int SERVICE_RANKING = 1000;

  @PostConstruct
  void init() {
    // The other serializers are looked up through the bean manager: @All and Instance apply the alternative
    // resolution that makes this bean the only one visible to them (it is an alternative so that it is the one
    // injected wherever a single MediaPackageSerializer is needed).
    BeanManager beans = Arc.container().beanManager();
    for (Bean<?> bean : beans.getBeans(MediaPackageSerializer.class, Any.Literal.INSTANCE)) {
      if (!ChainingMediaPackageSerializer.class.equals(bean.getBeanClass())) {
        addMediaPackageSerializer((MediaPackageSerializer) beans.getReference(bean, MediaPackageSerializer.class,
            beans.createCreationalContext(bean)));
      }
    }
  }

  void addMediaPackageSerializer(MediaPackageSerializer serializer) {
    serializers.add(serializer);
    Collections.sort(serializers, new Comparator<MediaPackageSerializer>() {
      @Override
      public int compare(MediaPackageSerializer o1, MediaPackageSerializer o2) {
        return o1.getRanking() - o2.getRanking();
      }
    });
    logger.info("MediaPackageSerializer '{}' with ranking {} added to serializer chain.", serializer,
            serializer.getRanking());
  }

  void removeMediaPackageSerializer(MediaPackageSerializer serializer) {
    serializers.remove(serializer);
    logger.info("MediaPackageSerializer '{}' with ranking {} removed from serializer chain.", serializer,
            serializer.getRanking());
  }

  @Override
  public URI encodeURI(URI uri) throws URISyntaxException {
    URI result = uri;
    // Reverse the serializers list and apply encodeURI one by one
    for (int i = serializers.size() - 1; i >= 0; i--) {
      MediaPackageSerializer serializer = serializers.get(i);
      try {
        result = serializer.encodeURI(result);
      } catch (URISyntaxException e) {
        logger.warn("Error while encoding URI with serializer '{}':", serializer, e);
        throw e;
      }
    }
    return result;
  }

  @Override
  public URI decodeURI(URI uri) throws URISyntaxException {
    URI result = uri;
    // Apply decodeURI in order
    for (MediaPackageSerializer serializer : serializers) {
      try {
        result = serializer.decodeURI(result);
      } catch (URISyntaxException e) {
        logger.warn("Error while encoding URI with serializer '{}':", serializer, e);
        throw e;
      }
    }
    return result;
  }

  @Override
  public int getRanking() {
    return RANKING;
  }

}
