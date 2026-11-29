/*
 * Copyright (C) 2022 DANS - Data Archiving and Networked Services (info@dans.knaw.nl)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package nl.knaw.dans.datavaultcli;

import nl.knaw.dans.datavaultcli.config.DataVaultConfiguration;
import org.apache.hc.core5.http.message.BasicHttpRequest;
import org.apache.hc.core5.http.message.BasicHttpResponse;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.apache.hc.core5.http.protocol.HttpCoreContext;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;
import picocli.CommandLine.ParameterException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataVaultCliWaitIfUnavailableTest {
    private final HttpContext context = contextFor("GET");

    private static HttpContext contextFor(String method) {
        var context = HttpCoreContext.create();
        context.setRequest(new BasicHttpRequest(method, "/"));
        return context;
    }

    private static BasicHttpResponse unavailable(int retryAfterSeconds) {
        var response = new BasicHttpResponse(503);
        response.addHeader("Retry-After", String.valueOf(retryAfterSeconds));
        return response;
    }

    private static DataVaultCli parse(String... args) {
        var cli = new DataVaultCli();
        new CommandLine(cli).parseArgs(args);
        return cli;
    }

    @Test
    void without_the_option_a_503_is_not_retried() {
        var strategy = parse("-r", "example").createRetryStrategy(2);

        assertThat(strategy.retryRequest(unavailable(1), 1, context)).isFalse();
    }

    @Test
    void with_the_option_without_a_maximum_a_503_is_retried_once() {
        var strategy = parse("-r", "example", "-w").createRetryStrategy(2);

        assertThat(strategy.retryRequest(unavailable(3600), 1, context)).isTrue();
        assertThat(strategy.retryRequest(unavailable(3600), 2, context)).isFalse();
    }

    @Test
    void with_a_maximum_a_503_asking_for_a_longer_wait_is_not_retried() {
        var strategy = parse("-r", "example", "--wait-if-unavailable=20m").createRetryStrategy(2);

        assertThat(strategy.retryRequest(unavailable(20 * 60 + 1), 1, context)).isFalse();
        assertThat(strategy.retryRequest(unavailable(20 * 60), 1, context)).isTrue();
    }

    @Test
    void with_the_option_a_503_to_a_request_that_makes_a_change_is_not_retried() {
        var strategy = parse("-r", "example", "-w").createRetryStrategy(2);

        assertThat(strategy.retryRequest(unavailable(1), 1, contextFor("POST"))).isFalse();
    }

    @Test
    void the_option_does_not_consume_the_subcommand_that_follows_it() {
        for (var option : List.of("-w", "--wait-if-unavailable", "-w=20m", "-w 20m", "--wait-if-unavailable 20m")) {
            var cli = new DataVaultCli();
            var commandLine = new CommandLine(cli);
            var config = new DataVaultConfiguration();
            config.setStorageRoots(Map.of());
            cli.configureCommandLine(commandLine, config);

            var result = commandLine.parseArgs(("-r example " + option + " layer status 1").split(" "));

            assertThat(result.subcommand().commandSpec().name()).as(option).isEqualTo("layer");
            assertThat(result.subcommand().subcommand().commandSpec().name()).as(option).isEqualTo("status");
            var hasMaximum = option.endsWith("20m");
            assertThat(cli.createRetryStrategy(2).retryRequest(unavailable(20 * 60 + 1), 1, contextFor("GET"))).as(option).isEqualTo(!hasMaximum);
            assertThat(cli.createRetryStrategy(2).retryRequest(unavailable(20 * 60), 1, contextFor("GET"))).as(option).isTrue();
        }
    }

    @Test
    void an_invalid_maximum_is_a_parameter_error() {
        assertThatThrownBy(() -> parse("-r", "example", "-w", "soon"))
            .isInstanceOf(ParameterException.class)
            .hasMessageContaining("'soon' is not a duration");
    }
}
