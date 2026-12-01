package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Clave de los límites por IP (#234): IPv4 tal cual, IPv6 por su prefijo /64. */
class LimitKeysTests {

    @Test
    @DisplayName("Una IPv4 es su propia clave")
    void anIpv4IsItsOwnKey() {
        assertThat(LimitKeys.of("203.0.113.5")).isEqualTo("203.0.113.5");
    }

    @Test
    @DisplayName("Dos IPv6 del mismo /64 comparten clave")
    void twoIpv6AddressesOfTheSameSlash64ShareTheKey() {
        assertThat(LimitKeys.of("2001:db8:1:2::1")).isEqualTo(LimitKeys.of("2001:db8:1:2:aaaa:bbbb:cccc:dddd"))
                .isEqualTo("2001:db8:1:2::/64");
    }

    @Test
    @DisplayName("Dos IPv6 de /64 distintos tienen claves distintas")
    void twoIpv6AddressesOfDifferentSlash64HaveDifferentKeys() {
        assertThat(LimitKeys.of("2001:db8:1:2::1")).isNotEqualTo(LimitKeys.of("2001:db8:1:3::1"));
    }

    @ParameterizedTest
    @CsvSource({
        "2001:db8:1:2::1, 2001:0db8:0001:0002:0000:0000:0000:0001",
        "2001:db8:1:2::1, 2001:DB8:1:2:0:0:0:1",
        "::1, 0:0:0:0:0:0:0:1",
    })
    @DisplayName("Una IPv6 abreviada y la misma escrita entera dan la misma clave")
    void compressedAndExpandedFormsOfAnIpv6GiveTheSameKey(String compressed, String expanded) {
        assertThat(LimitKeys.of(compressed)).isEqualTo(LimitKeys.of(expanded));
    }

    @Test
    @DisplayName("Una IPv4 escrita como IPv6 (::ffff:a.b.c.d) cuenta como la IPv4")
    void anIpv4MappedIpv6CountsAsTheIpv4() {
        assertThat(LimitKeys.of("::ffff:203.0.113.5")).isEqualTo("203.0.113.5");
    }

    @Test
    @DisplayName("En el borde del /64, una dirección que solo cambia en el cuarto grupo ya es de otro /64")
    void anAddressThatOnlyChangesInTheFourthGroupIsInAnotherSlash64() {
        assertThat(LimitKeys.of("2001:db8:1:2:ffff:ffff:ffff:ffff")).isEqualTo("2001:db8:1:2::/64");
        assertThat(LimitKeys.of("2001:db8:1:3::")).isEqualTo("2001:db8:1:3::/64");
    }

    @Test
    @DisplayName("Una IPv6 con zona (fe80::1%eth0) no es una IP literal para el límite y se queda como está")
    void anIpv6WithAZoneStaysAsItIs() {
        assertThat(LimitKeys.of("fe80::1%eth0")).isEqualTo("fe80::1%eth0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "example.com", "no es una ip", "1:2", ""})
    @DisplayName("Lo que no es una IP literal se queda como está, sin consultar el DNS")
    void anythingThatIsNotAnIpLiteralStaysAsItIs(String value) {
        assertThat(LimitKeys.of(value)).isEqualTo(value);
    }
}
