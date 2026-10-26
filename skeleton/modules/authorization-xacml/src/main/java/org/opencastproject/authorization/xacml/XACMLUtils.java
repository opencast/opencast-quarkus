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
package org.opencastproject.authorization.xacml;

import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.security.api.AccessControlEntry;
import org.opencastproject.security.api.AccessControlList;
import org.opencastproject.util.XmlSafeParser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Utility implementation for dealing with XACML data.
 * <p>
 * Reads and writes the small subset of XACML 2.0 that Opencast uses to store ACLs. This used to go through the
 * JAXB beans of jboss-xacml, which are not needed for that; the generated documents are byte-identical to the ones
 * written by the old implementation (tasks/proposals/xacml.md).
 */
public final class XACMLUtils {

  /** XACML rule for combining policies */
  public static final String RULE_COMBINING_ALG
      = "urn:oasis:names:tc:xacml:1.0:rule-combining-algorithm:permit-overrides";
  /** XACML urn for actions */
  public static final String ACTION_IDENTIFIER = "urn:oasis:names:tc:xacml:1.0:action:action-id";
  /** XACML urn for resources */
  public static final String RESOURCE_IDENTIFIER = "urn:oasis:names:tc:xacml:1.0:resource:resource-id";
  /** XACML urn for subject */
  public static final String SUBJECT_IDENTIFIER = "urn:oasis:names:tc:xacml:1.0:subject:subject-id";
  /** XACML urn for roles */
  public static final String SUBJECT_ROLE_IDENTIFIER = "urn:oasis:names:tc:xacml:2.0:subject:role";
  /** XACML urn for string equality */
  public static final String XACML_STRING_EQUAL = "urn:oasis:names:tc:xacml:1.0:function:string-equal";
  /** XACML urn for string equality */
  public static final String XACML_STRING_IS_IN = "urn:oasis:names:tc:xacml:1.0:function:string-is-in";
  /** W3C String data type */
  public static final String W3C_STRING = "http://www.w3.org/2001/XMLSchema#string";
  /** The policy assertion issuer */
  public static final String ISSUER = "matterhorn";
  /** The XACML 2.0 policy namespace */
  public static final String XACML_NAMESPACE = "urn:oasis:names:tc:xacml:2.0:policy:schema:os";

  /** The logging facility */
  private static final Logger logger = LoggerFactory.getLogger(XACMLUtils.class);

  /**
   * Children of a policy that the old JAXB binding collected in the same list as the rules. The old parser rejected
   * them as "not a rule"; other unknown children were silently ignored.
   */
  private static final Set<String> NON_RULE_CHILDREN
      = Set.of("CombinerParameters", "RuleCombinerParameters", "VariableDefinition");

  /**
   * Private constructor to disable clients from instantiating this class.
   */
  private XACMLUtils() {
  }

  /**
   * Parses a XACML into an {@link AccessControlList}.
   * <p>
   * Only rules which follow the structure of those created by {@link #getXacml(MediaPackage, AccessControlList)} may be
   * successfully parsed. All other rules are ignored.
   *
   * @param xacml
   *          the XACML to parse
   * @return the ACL, never {@code null}
   * @throws XACMLParsingException
   *           if parsing fails
   */
  public static AccessControlList parseXacml(InputStream xacml) throws XACMLParsingException {
    final Document doc;
    try {
      doc = XmlSafeParser.parse(xacml);
    } catch (Exception e) {
      throw new XACMLParsingException("XACML could not be parsed", e);
    }
    final Element policy = doc.getDocumentElement();
    if (!is(policy, "Policy")) {
      throw new XACMLParsingException("XACML could not be parsed: unexpected root element " + policy.getNodeName());
    }

    final AccessControlList acl = new AccessControlList();
    final List<AccessControlEntry> entries = acl.getEntries();
    for (Element child : children(policy)) {
      if (!is(child, "Rule")) {
        if (inXacmlNamespace(child) && NON_RULE_CHILDREN.contains(child.getLocalName())) {
          throw new XACMLParsingException("Element " + child.getLocalName() + " of policy is not a rule");
        }
        continue;
      }
      final String ruleId = child.getAttribute("RuleId");
      final Element target = first(child, "Target");
      if (target == null) {
        if (ruleId.equals("DenyRule")) {
          logger.trace("Skipping global deny rule");
          continue;
        }
        throw new XACMLParsingException("Empty rule " + ruleId + " in policy");
      }

      final String action;
      String role = null;
      try {
        action = content(first(first(first(first(target, "Actions"), "Action"), "ActionMatch"), "AttributeValue"));
        for (Element element : children(first(first(child, "Condition"), "Apply"))) {
          if (is(element, "AttributeValue")) {
            role = content(element);
            break;
          }
        }
      } catch (RuntimeException e) {
        throw new XACMLParsingException("Rule " + ruleId + " of policy could not be parsed", e);
      }
      if (role == null) {
        throw new XACMLParsingException("Unable to find role in rule " + ruleId + " of policy");
      }
      final String effect = child.getAttribute("Effect");
      if (!effect.equals("Permit") && !effect.equals("Deny")) {
        throw new XACMLParsingException("Invalid effect '" + effect + "' in rule " + ruleId + " of policy");
      }
      entries.add(new AccessControlEntry(role, action, effect.equals("Permit")));
    }
    return acl;
  }

  /**
   * Builds an xml string containing the xacml for the mediapackage.
   *
   * @param mediapackage
   *          the mediapackage
   * @param accessControlList
   *          the tuples of roles to actions
   * @return the XACML document
   */
  public static String getXacml(MediaPackage mediapackage, AccessControlList accessControlList) {
    final String id = mediapackage.getIdentifier().toString();
    final StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
    b.append("<Policy PolicyId=\"").append(attribute(id)).append("\" Version=\"2.0\" RuleCombiningAlgId=\"")
        .append(RULE_COMBINING_ALG).append("\" xmlns=\"").append(XACML_NAMESPACE).append("\">");
    // TODO: Add target/resources to rule
    b.append("<Target><Resources><Resource><ResourceMatch MatchId=\"").append(XACML_STRING_EQUAL).append("\">")
        .append(attributeValue(id)).append("<ResourceAttributeDesignator AttributeId=\"").append(RESOURCE_IDENTIFIER)
        .append("\" DataType=\"").append(W3C_STRING).append("\"/></ResourceMatch></Resource></Resources></Target>");

    // One rule per entry
    for (AccessControlEntry ace : accessControlList.getEntries()) {
      final boolean allow = ace.isAllow();
      b.append("<Rule RuleId=\"").append(attribute(ace.getRole() + "_" + ace.getAction() + (allow ? "_Permit" : "_Deny")))
          .append("\" Effect=\"").append(allow ? "Permit" : "Deny").append("\">");
      b.append("<Target><Actions><Action><ActionMatch MatchId=\"").append(XACML_STRING_EQUAL).append("\">")
          .append(attributeValue(ace.getAction())).append("<ActionAttributeDesignator AttributeId=\"")
          .append(ACTION_IDENTIFIER).append("\" DataType=\"").append(W3C_STRING)
          .append("\"/></ActionMatch></Action></Actions></Target>");
      b.append("<Condition><Apply FunctionId=\"").append(XACML_STRING_IS_IN).append("\">")
          .append(attributeValue(ace.getRole())).append("<SubjectAttributeDesignator AttributeId=\"")
          .append(SUBJECT_ROLE_IDENTIFIER).append("\" DataType=\"").append(W3C_STRING)
          .append("\"/></Apply></Condition></Rule>");
    }

    // The global deny rule
    b.append("<Rule RuleId=\"DenyRule\" Effect=\"Deny\"/></Policy>");
    return b.toString();
  }

  private static String attributeValue(String value) {
    return "<AttributeValue DataType=\"" + W3C_STRING + "\">" + text(value) + "</AttributeValue>";
  }

  /** Escapes text content like the JAXB reference implementation did. */
  static String text(String s) {
    return escape(s, false);
  }

  /** Escapes attribute values like the JAXB reference implementation did. */
  static String attribute(String s) {
    return escape(s, true);
  }

  private static String escape(String s, boolean attribute) {
    final StringBuilder b = new StringBuilder(s.length() + 16);
    for (char c : s.toCharArray()) {
      switch (c) {
        case '&' -> b.append("&amp;");
        case '<' -> b.append("&lt;");
        case '>' -> b.append("&gt;");
        case '"' -> b.append(attribute ? "&quot;" : "\"");
        case '\r' -> b.append("&#13;");
        case '\n' -> b.append(attribute ? "&#10;" : "\n");
        default -> b.append(c);
      }
    }
    return b.toString();
  }

  private static boolean inXacmlNamespace(Node n) {
    return XACML_NAMESPACE.equals(n.getNamespaceURI());
  }

  private static boolean is(Node n, String localName) {
    return inXacmlNamespace(n) && localName.equals(n.getLocalName());
  }

  /** The text of a value element. An empty value is an error (the JAXB binding had no content to read then). */
  private static String content(Element value) {
    final String text = value.getTextContent();
    if (text.isEmpty()) {
      throw new IllegalStateException("Empty value");
    }
    return text;
  }

  /** The first child element with the given name; {@code null} if there is none (or if the parent is {@code null}). */
  private static Element first(Element parent, String localName) {
    if (parent == null) {
      return null;
    }
    for (Element e : children(parent)) {
      if (is(e, localName)) {
        return e;
      }
    }
    return null;
  }

  private static List<Element> children(Element parent) {
    final List<Element> result = new ArrayList<>();
    for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element e) {
        result.add(e);
      }
    }
    return result;
  }
}
