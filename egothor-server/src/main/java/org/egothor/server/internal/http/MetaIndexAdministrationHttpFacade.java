/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.server.internal.http;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationContext;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService.CandidateView;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService.GroupView;
import org.egothor.server.internal.metaindex.MetaIndexAdministrationService.MemberView;

/** Safe JSON boundary for targeted metaindex definition administration. */
final class MetaIndexAdministrationHttpFacade {

    enum Operation {
        LIST, GET, INVENTORY, CREATE, UPDATE, ADD_MEMBER, UPDATE_WEIGHT, REMOVE_MEMBER, DELETE
    }

    private final MetaIndexAdministrationService service;
    private final Clock clock;

    MetaIndexAdministrationHttpFacade(final MetaIndexAdministrationService service, final Clock clock) {
        this.service = Objects.requireNonNull(service, "service");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    HttpTransportResponse execute(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final HttpRequestIdentity identity,
            final Operation operation,
            final String groupId,
            final String body) {
        final MetaIndexAdministrationContext context = new MetaIndexAdministrationContext(
                session, snapshot, identity.authenticationContext(), identity.browserBinding(), clock.instant());
        final Map<String, Object> input = body == null ? Map.of() : HttpTransportJson.parseObject(body);
        try {
            return switch (operation) {
                case LIST -> list(context);
                case GET -> group(service.get(groupId, context));
                case INVENTORY -> inventory(context);
                case CREATE -> create(input, context);
                case UPDATE -> update(groupId, input, context);
                case ADD_MEMBER -> addMember(groupId, input, context);
                case UPDATE_WEIGHT -> updateWeight(groupId, input, context);
                case REMOVE_MEMBER -> removeMember(groupId, input, context);
                case DELETE -> delete(groupId, input, context);
            };
        } catch (final SecurityException | ServerCatalogFormatException exception) {
            return unavailable(identity);
        } catch (final IllegalArgumentException exception) {
            return unavailable(identity);
        }
    }

    private HttpTransportResponse list(final MetaIndexAdministrationContext context) {
        final List<GroupView> groups = service.list(context);
        final StringBuilder builder = new StringBuilder(32 + groups.size() * 96);
        builder.append("{\"metaIndexes\":[");
        for (int position = 0; position < groups.size(); position++) {
            if (position > 0) {
                builder.append(',');
            }
            appendGroup(builder, groups.get(position));
        }
        builder.append("]}");
        return HttpTransportResponse.json(200, builder.toString());
    }

    private HttpTransportResponse inventory(final MetaIndexAdministrationContext context) {
        final List<CandidateView> candidates = service.inventory(context);
        final StringBuilder builder = new StringBuilder(24 + candidates.size() * 48);
        builder.append("{\"indexes\":[");
        for (int position = 0; position < candidates.size(); position++) {
            if (position > 0) {
                builder.append(',');
            }
            final CandidateView candidate = candidates.get(position);
            builder.append("{\"indexId\":").append(HttpTransportJson.quote(candidate.id()))
                    .append(",\"displayName\":").append(HttpTransportJson.quote(candidate.label()))
                    .append('}');
        }
        builder.append("]}");
        return HttpTransportResponse.json(200, builder.toString());
    }

    private HttpTransportResponse create(
            final Map<String, Object> input,
            final MetaIndexAdministrationContext context) {
        final String id = HttpTransportJson.requireString(input, "id", 64);
        final GroupView created = service.create(
                id, HttpTransportJson.requireString(input, "name", 256),
                description(input), prefetchPages(input), context);
        return HttpTransportResponse.json(201, groupJson(created));
    }

    private HttpTransportResponse update(
            final String groupId,
            final Map<String, Object> input,
            final MetaIndexAdministrationContext context) {
        service.updateDetails(groupId, revision(input), incarnation(input),
                HttpTransportJson.requireString(input, "name", 256), description(input),
                prefetchPages(input), context);
        return group(service.get(groupId, context));
    }

    private HttpTransportResponse addMember(
            final String groupId,
            final Map<String, Object> input,
            final MetaIndexAdministrationContext context) {
        service.addMember(groupId, revision(input), incarnation(input), physicalId(input), weight(input), context);
        return group(service.get(groupId, context));
    }

    private HttpTransportResponse updateWeight(
            final String groupId,
            final Map<String, Object> input,
            final MetaIndexAdministrationContext context) {
        service.updateWeight(groupId, revision(input), incarnation(input), physicalId(input), weight(input), context);
        return group(service.get(groupId, context));
    }

    private HttpTransportResponse removeMember(
            final String groupId,
            final Map<String, Object> input,
            final MetaIndexAdministrationContext context) {
        service.removeMember(groupId, revision(input), incarnation(input), physicalId(input), context);
        return group(service.get(groupId, context));
    }

    private HttpTransportResponse delete(
            final String groupId,
            final Map<String, Object> input,
            final MetaIndexAdministrationContext context) {
        if (!Boolean.TRUE.equals(input.get("confirmDefinitionOnly"))) {
            throw new IllegalArgumentException("Definition-only deletion confirmation is required.");
        }
        service.delete(groupId, revision(input), incarnation(input), context);
        return HttpTransportResponse.noContent();
    }

    private static String description(final Map<String, Object> input) {
        final String value = HttpTransportJson.optionalString(input, "description", 1_024);
        return value == null ? "" : value;
    }

    private static int prefetchPages(final Map<String, Object> input) {
        return Math.toIntExact(HttpTransportJson.optionalLong(input, "prefetchPages", 1L));
    }

    private static long revision(final Map<String, Object> input) {
        final long value = HttpTransportJson.optionalLong(input, "revision", -1L);
        if (value < 0L) {
            throw new IllegalArgumentException("Expected revision is required.");
        }
        return value;
    }

    private static String incarnation(final Map<String, Object> input) {
        return HttpTransportJson.requireString(input, "incarnationId", 128);
    }

    private static String physicalId(final Map<String, Object> input) {
        return HttpTransportJson.requireString(input, "physicalIndexId", 64);
    }

    private static BigDecimal weight(final Map<String, Object> input) {
        return new BigDecimal(HttpTransportJson.requireString(input, "weight", 32));
    }

    private static HttpTransportResponse group(final GroupView value) {
        return HttpTransportResponse.json(200, groupJson(value));
    }

    private static String groupJson(final GroupView value) {
        final StringBuilder builder = new StringBuilder(128 + value.members().size() * 64);
        appendGroup(builder, value);
        return builder.toString();
    }

    private static void appendGroup(final StringBuilder builder, final GroupView value) {
        builder.append("{\"id\":").append(HttpTransportJson.quote(value.id()))
                .append(",\"incarnationId\":").append(HttpTransportJson.quote(value.incarnationId()))
                .append(",\"name\":").append(HttpTransportJson.quote(value.name()))
                .append(",\"description\":").append(HttpTransportJson.quote(value.description()))
                .append(",\"revision\":").append(value.revision())
                .append(",\"prefetchPages\":").append(value.prefetchPages())
                .append(",\"members\":[");
        for (int position = 0; position < value.members().size(); position++) {
            if (position > 0) {
                builder.append(',');
            }
            final MemberView member = value.members().get(position);
            builder.append("{\"physicalIndexId\":").append(HttpTransportJson.quote(member.id()))
                    .append(",\"displayName\":").append(HttpTransportJson.quote(member.label()))
                    .append(",\"weight\":").append(HttpTransportJson.quote(member.weight().toPlainString()))
                    .append('}');
        }
        builder.append("]}");
    }

    private static HttpTransportResponse unavailable(final HttpRequestIdentity identity) {
        return HttpTransportRouter.error(404, "META_INDEX_UNAVAILABLE",
                "Metaindex is unavailable.", identity, false);
    }
}
