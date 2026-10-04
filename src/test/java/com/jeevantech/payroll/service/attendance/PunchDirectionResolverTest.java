package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@DisplayName("Punch direction — the device outranks what the machine logged")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PunchDirectionResolverTest {

    @Mock private AttendanceDeviceRepository deviceRepository;

    private PunchDirectionResolver resolver;

    private static final LocalDate DAY = LocalDate.of(2026, 8, 17);

    @BeforeEach
    void setUp() {
        resolver = new PunchDirectionResolver(deviceRepository);
        when(deviceRepository.findAll()).thenReturn(List.of(
                device(1L, "IN-GATE",  "IN",         "AAA111", 6),
                device(2L, "OUT-GATE", "OUT",        "BBB222", 7),
                device(3L, "BOTH",     "IN_AND_OUT", "CCC333", 8)));
    }

    private static AttendanceDevice device(Long id, String name, String type, String serial, int no) {
        return AttendanceDevice.builder()
                .deviceId(id).deviceName(name).deviceType(type)
                .esslSerial(serial).deviceNo(no).isActive(true)
                .build();
    }

    private static EmpAttendRawPunch punch(String deviceId, String direction, int hour, int min) {
        return EmpAttendRawPunch.builder()
                .deviceId(deviceId)
                .punchDirection(direction)
                .punchTime(DAY.atTime(hour, min))
                .build();
    }

    @Nested
    @DisplayName("A typed device pins the direction")
    class TypedDevices {

        @Test
        @DisplayName("an IN reader that stamped OUT still records an arrival")
        void inDeviceLoggingOutIsStillAnIn() {
            assertThat(resolver.resolveDirection("eSSL-AAA111", "OUT")).isEqualTo("IN");
            assertThat(resolver.resolveDirection("eSSL-AAA111", "1")).isEqualTo("IN");
        }

        @Test
        @DisplayName("an OUT reader that stamped IN still records a departure")
        void outDeviceLoggingInIsStillAnOut() {
            assertThat(resolver.resolveDirection("eSSL-BBB222", "IN")).isEqualTo("OUT");
            assertThat(resolver.resolveDirection("eSSL-BBB222", "0")).isEqualTo("OUT");
        }

        @Test
        @DisplayName("a two-way reader is taken at its word")
        void twoWayDeviceKeepsItsPayload() {
            assertThat(resolver.resolveDirection("eSSL-CCC333", "OUT")).isEqualTo("OUT");
            assertThat(resolver.resolveDirection("eSSL-CCC333", "IN")).isEqualTo("IN");
        }

        @Test
        @DisplayName("a device is recognised by serial, prefixed serial, machine number or key")
        void everyIdentifierResolves() {
            assertThat(resolver.deviceTypeFor("AAA111")).isEqualTo("IN");
            assertThat(resolver.deviceTypeFor("eSSL-AAA111")).isEqualTo("IN");
            assertThat(resolver.deviceTypeFor("essl-aaa111")).isEqualTo("IN");
            assertThat(resolver.deviceTypeFor("7")).isEqualTo("OUT");
            assertThat(resolver.deviceTypeFor("UNKNOWN-DEV")).isNull();
            assertThat(resolver.deviceTypeFor(null)).isNull();
        }

        @Test
        @DisplayName("lower-case directions are honoured, not silently read as arrivals")
        void lowerCaseDirectionsSurvive() {
            // The verdict loop used case-sensitive equals, so a punch stored as "out" contributed
            // neither a first IN nor a last OUT and pushed the day down the no-pair branch.
            assertThat(resolver.resolveDirection(null, "out")).isEqualTo("OUT");
            assertThat(resolver.resolveDirection(null, "Out")).isEqualTo("OUT");
            assertThat(resolver.resolveDirection(null, "in")).isEqualTo("IN");
        }
    }

    @Nested
    @DisplayName("The day's pair")
    class DailyPair {

        @Test
        @DisplayName("a two-way reader's own directions are ignored — position decides")
        void theRecordedDirectionsAreNotConsulted() {
            // Four taps on a two-way reader, whose payload claims IN, OUT, IN, OUT. The payload is
            // not read: the earliest tap is the arrival and the latest is the departure. Here the
            // two readings agree, so the VALUES are unchanged from the old behaviour -- what
            // changes is that the answer is now marked as derived, because that is where it came
            // from. The middle two taps are correctly ignored either way.
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-CCC333", "IN", 9, 2),
                    punch("eSSL-CCC333", "OUT", 13, 0),
                    punch("eSSL-CCC333", "IN", 13, 40),
                    punch("eSSL-CCC333", "OUT", 18, 6)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(9, 2));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(18, 6));
            assertThat(pair.derived())
                    .as("the pair came from ordering, not from the machine's own labels")
                    .isTrue();
        }

        @Test
        @DisplayName("a payload that disagrees with the order cannot invert the day")
        void aMisleadingPayloadIsHarmless() {
            // The payload here is backwards: the morning tap says OUT and the evening tap says IN.
            // Reading it would produce an inverted pair and negative hours. Position gives the
            // right answer regardless, which is the whole reason the field is no longer trusted.
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-CCC333", "OUT", 6, 5),
                    punch("eSSL-CCC333", "IN", 14, 20)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(6, 5));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(14, 20));
            assertThat(pair.derived()).isTrue();
        }

        @Test
        @DisplayName("a single tap on a two-way reader is an arrival, not a zero-hour day")
        void oneUntaggedTapLeavesTheDepartureMissing() {
            var pair = resolver.resolvePair(List.of(punch("eSSL-CCC333", "IN", 6, 2)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(6, 2));
            assertThat(pair.lastOut())
                    .as("one tap cannot be both halves of a day; the day must stay incomplete so "
                            + "somebody looks at it")
                    .isNull();
        }

        @Test
        @DisplayName("an untagged tap fills the half a pinned reader left empty")
        void anUntaggedTapCompletesAPinnedHalf() {
            // Entrance reader in the morning, then a two-way reader on the way out.
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-AAA111", "IN", 6, 3),      // device tagged IN
                    punch("eSSL-CCC333", "IN", 14, 25)));  // two-way, payload says IN

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(6, 3));
            assertThat(pair.lastOut())
                    .as("the day had no departure, so the untagged evening tap supplies it even "
                            + "though its payload claims IN")
                    .isEqualTo(DAY.atTime(14, 25));
        }

        @Test
        @DisplayName("an untagged tap outside the pinned envelope widens it")
        void anUntaggedTapCanWidenThePinnedEnvelope() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-CCC333", "IN", 5, 30),     // two-way, earlier than the entrance tap
                    punch("eSSL-AAA111", "IN", 6, 10),     // tagged IN
                    punch("eSSL-BBB222", "OUT", 14, 5),    // tagged OUT
                    punch("eSSL-CCC333", "IN", 15, 0)));   // two-way, later than the exit tap

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(5, 30));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(15, 0));
        }

        @Test
        @DisplayName("a two-way reader logging every tap as IN gives first tap in, last tap out")
        void derivesFromOrderingWhenAllTapsAgree() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-CCC333", "IN", 8, 58),
                    punch("eSSL-CCC333", "IN", 13, 2),
                    punch("eSSL-CCC333", "IN", 13, 45),
                    punch("eSSL-CCC333", "IN", 18, 4)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(8, 58));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(18, 4));
            assertThat(pair.derived()).isTrue();
        }

        @Test
        @DisplayName("the same holds when a two-way reader logs everything as OUT")
        void derivesWhenAllTapsAreOut() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-CCC333", "OUT", 6, 5),
                    punch("eSSL-CCC333", "OUT", 14, 10)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(6, 5));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(14, 10));
            assertThat(pair.derived()).isTrue();
        }

        @Test
        @DisplayName("a departure is never invented from a reader that cannot record one")
        void doesNotFabricateAnOutFromAnInOnlyDevice() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-AAA111", "IN", 9, 1),
                    punch("eSSL-AAA111", "OUT", 18, 10)));   // device forces both to IN

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(9, 1));
            assertThat(pair.lastOut()).isNull();             // stays a missing-out anomaly
            assertThat(pair.derived()).isFalse();
        }

        @Test
        @DisplayName("typed readers on either side pair up without any derivation")
        void pinnedDevicesOnBothSidesPair() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-AAA111", "OUT", 9, 0),    // IN reader  -> IN
                    punch("eSSL-BBB222", "IN", 18, 0)));  // OUT reader -> OUT

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(9, 0));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(18, 0));
            assertThat(pair.derived()).isFalse();
        }

        @Test
        @DisplayName("one lone tap cannot be split into an arrival and a departure")
        void singlePunchIsNotSplit() {
            var pair = resolver.resolvePair(List.of(punch("eSSL-CCC333", "IN", 9, 0)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(9, 0));
            assertThat(pair.lastOut()).isNull();
        }

        @Test
        @DisplayName("punches arriving out of order are sorted before the pair is taken")
        void unorderedPunchesAreSorted() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-CCC333", "IN", 18, 4),
                    punch("eSSL-CCC333", "IN", 8, 58)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(8, 58));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(18, 4));
        }

        @Test
        @DisplayName("an unregistered device is treated as capable of both directions")
        void unregisteredDeviceIsDerivable() {
            var pair = resolver.resolvePair(List.of(
                    punch("eSSL-ZZZ999", "in", 7, 30),
                    punch("eSSL-ZZZ999", "in", 16, 45)));

            assertThat(pair.firstIn()).isEqualTo(DAY.atTime(7, 30));
            assertThat(pair.lastOut()).isEqualTo(DAY.atTime(16, 45));
            assertThat(pair.derived()).isTrue();
        }

        @Test
        @DisplayName("no punches gives an empty pair rather than an error")
        void emptyDay() {
            assertThat(resolver.resolvePair(List.of()).firstIn()).isNull();
            assertThat(resolver.resolvePair(null).lastOut()).isNull();
        }

        @Test
        @DisplayName("a night shift's pair spans midnight")
        void nightShiftPairCrossesMidnight() {
            LocalDateTime in  = DAY.atTime(22, 10);
            LocalDateTime out = DAY.plusDays(1).atTime(6, 20);
            var pair = resolver.resolvePair(List.of(
                    EmpAttendRawPunch.builder().deviceId("eSSL-CCC333").punchDirection("IN").punchTime(in).build(),
                    EmpAttendRawPunch.builder().deviceId("eSSL-CCC333").punchDirection("IN").punchTime(out).build()));

            assertThat(pair.firstIn()).isEqualTo(in);
            assertThat(pair.lastOut()).isEqualTo(out);
            assertThat(pair.derived()).isTrue();
        }
    }
}
