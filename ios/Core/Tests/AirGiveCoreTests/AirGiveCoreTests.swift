import XCTest
@testable import AirGiveCore

final class BeaconPayloadTests: XCTestCase {

    /// Message écrit octet par octet, comme l'émet l'application Android en diffusion étendue.
    func testDecodeAndroidExtendedPayload() {
        var bytes: [UInt8] = [0x41, 0x47, 0x01]
        bytes += Array("k3m9pq".utf8) + [0x1F]
        bytes += Array("~jeromes0a6x".utf8) + [0x1F]
        bytes += Array("Hélène".utf8) + [0x1F]
        bytes += Array("Merci, bonne journée !".utf8) + [0x1F]
        bytes += Array("12,110,1,a1b2,".utf8)
        let p = BeaconPayload.decode(payload: bytes)
        XCTAssertEqual(p?.id, "k3m9pq")
        XCTAssertEqual(p?.link, "https://pay.lydia.me/l?t=jeromes0a6x")
        XCTAssertEqual(p?.name, "Hélène")
        XCTAssertEqual(p?.thanks, "Merci, bonne journée !")
        XCTAssertEqual(p?.donationSeq, 12)
        XCTAssertEqual(p?.lastDonationCents, 110)
        XCTAssertEqual(p?.confirms, true)
        XCTAssertEqual(p?.photoTag, "a1b2")
        // Ancien format, sans 6e champ : la personne accepte les listes « croisés ».
        XCTAssertEqual(p?.unlisted, false)
    }

    /// 6e champ du dernier don : 1 si le receveur refuse les listes « croisés récemment ».
    func testDecodeUnlistedField() {
        var bytes: [UInt8] = [0x41, 0x47, 0x01]
        bytes += Array("k3m9pq".utf8) + [0x1F] + Array("~jeromes0a6x".utf8) + [0x1F]
        bytes += Array("Jo".utf8) + [0x1F] + Array("Merci".utf8) + [0x1F]
        XCTAssertEqual(BeaconPayload.decode(payload: bytes + Array("1,100,1,a1b2,,1".utf8))?.unlisted, true)
        XCTAssertEqual(BeaconPayload.decode(payload: bytes + Array("1,100,1,a1b2,,0".utf8))?.unlisted, false)
        XCTAssertEqual(BeaconPayload.decode(payload: bytes)?.unlisted, false, "diffusion réduite")
    }

    /// Diffusion réduite (téléphones sans Bluetooth étendu) : pas de dernier don, prénom tronqué ou vide.
    func testDecodeLegacyPayload() {
        var bytes: [UInt8] = [0x41, 0x47, 0x01]
        bytes += Array("k3m9pq".utf8) + [0x1F] + Array("~jeromes0a6x".utf8) + [0x1F] + Array("H".utf8) + [0x1F]
        let p = BeaconPayload.decode(payload: bytes)
        XCTAssertEqual(p?.name, "H")
        XCTAssertEqual(p?.thanks, "")
        XCTAssertNil(p?.donationSeq)
        XCTAssertEqual(p?.confirms, false)
        XCTAssertEqual(p?.photoTag, "")
    }

    func testManufacturerDataNeedsCompanyId() {
        let payload = BeaconPayload.encode(BeaconProfile(id: "abc234", link: "https://pay.lydia.me/l?t=x", name: "Jo", thanks: ""))
        XCTAssertNotNil(BeaconPayload.decode(manufacturerData: Data([0xFF, 0xFF] + payload)))
        XCTAssertNil(BeaconPayload.decode(manufacturerData: Data([0x4C, 0x00] + payload)), "autre fabricant")
        XCTAssertNil(BeaconPayload.decode(manufacturerData: Data([0xFF])))
    }

    func testRejectsForeignOrBrokenPayloads() {
        XCTAssertNil(BeaconPayload.decode(payload: []))
        XCTAssertNil(BeaconPayload.decode(payload: [0x41, 0x47, 0x02, 0x61, 0x1F, 0x62]), "autre version")
        XCTAssertNil(BeaconPayload.decode(payload: [0x58, 0x58, 0x01, 0x61, 0x1F, 0x62]), "autre application")
        XCTAssertNil(BeaconPayload.decode(payload: [0x41, 0x47, 0x01, 0x61]), "pas de lien")
        XCTAssertNil(BeaconPayload.decode(payload: [0x41, 0x47, 0x01, 0x1F, 0x62]), "identifiant vide")
    }

    func testRoundTripKeepsFullLinks() {
        let p = BeaconProfile(
            id: "abc234", link: "https://lydia.me/autre?x=1&y=2", name: "Malik", thanks: "Merci",
            donationSeq: 0, lastDonationCents: 0, confirms: false, photoTag: ""
        )
        XCTAssertEqual(BeaconPayload.decode(payload: BeaconPayload.encode(p)), p)
        var hiddenFromLists = p
        hiddenFromLists.unlisted = true
        XCTAssertEqual(BeaconPayload.decode(payload: BeaconPayload.encode(hiddenFromLists)), hiddenFromLists)
    }

    func testInvalidUtf8DoesNotCrash() {
        let bytes: [UInt8] = [0x41, 0x47, 0x01, 0x61, 0x1F, 0x7E, 0x62, 0x1F, 0xC3]
        XCTAssertEqual(BeaconPayload.decode(payload: bytes)?.id, "a")
    }
}

final class LydiaLinkTests: XCTestCase {

    func testBuildAddsAmountFeesAndEmail() {
        let url = LydiaLink.build(base: " https://pay.lydia.me/l?t=abc ", amountCents: 200, donorPaysFees: true, payerEmail: "a.b+c@exemple.fr")
        XCTAssertEqual(url, "https://pay.lydia.me/l?t=abc&a=200&f=1&e=a.b%2Bc%40exemple.fr")
    }

    func testBuildReplacesExistingParameters() {
        let url = LydiaLink.build(base: "https://pay.lydia.me/l?t=abc&a=999&f=1&e=x@y.fr", amountCents: 100, donorPaysFees: false, payerEmail: nil)
        XCTAssertEqual(url, "https://pay.lydia.me/l?t=abc&a=100")
    }

    func testBuildIgnoresInvalidEmail() {
        let url = LydiaLink.build(base: "https://pay.lydia.me/l?t=abc", amountCents: 500, payerEmail: "pas un email")
        XCTAssertEqual(url, "https://pay.lydia.me/l?t=abc&a=500&f=1")
    }

    func testLooksValid() {
        XCTAssertTrue(LydiaLink.looksValid("https://pay.lydia.me/l?t=abc"))
        XCTAssertTrue(LydiaLink.looksValid("https://lydia.me/x"))
        XCTAssertFalse(LydiaLink.looksValid("http://pay.lydia.me/l?t=abc"))
        XCTAssertFalse(LydiaLink.looksValid("https://lydia.me.exemple.fr/l"))
        XCTAssertFalse(LydiaLink.looksValid("https://fauxlydia.me/l"))
    }

    func testLooksLikeEmail() {
        XCTAssertTrue(LydiaLink.looksLikeEmail(" a@b.fr "))
        XCTAssertFalse(LydiaLink.looksLikeEmail("a@b"))
        XCTAssertFalse(LydiaLink.looksLikeEmail("a b@c.fr"))
    }
}

final class RulesTests: XCTestCase {

    func testProximityLevels() {
        XCTAssertEqual(Proximity.of(rssi: -45), .veryClose) // 1 m
        XCTAssertEqual(Proximity.of(rssi: -60), .close)     // environ 4 m
        XCTAssertEqual(Proximity.of(rssi: -80), .far)       // environ 25 m
        XCTAssertEqual(Proximity.of(rssi: -55), .veryClose) // environ 2,5 m
        XCTAssertEqual(Proximity.of(rssi: -68), .close)     // environ 8 m
        XCTAssertEqual(Proximity.of(rssi: -72), .far)       // environ 12 m
    }

    func testEuros() {
        XCTAssertEqual(Money.euros(200), "2 €")
        XCTAssertEqual(Money.euros(110), "1,10 €")
        XCTAssertEqual(Money.euros(205), "2,05 €")
    }

    func testConfirmation() {
        // Le numéro a changé et le montant correspond, avec ou sans les frais Lydia.
        XCTAssertTrue(Confirmation.isConfirmed(givenCents: 100, seqAtGift: 3, currentSeq: 4, lastDonationCents: 110))
        XCTAssertTrue(Confirmation.isConfirmed(givenCents: 100, seqAtGift: 3, currentSeq: 4, lastDonationCents: 100))
        XCTAssertTrue(Confirmation.isConfirmed(givenCents: 500, seqAtGift: 999, currentSeq: 1, lastDonationCents: 513))
        // Numéro inchangé, montant différent, ou receveur qui n'annonce rien.
        XCTAssertFalse(Confirmation.isConfirmed(givenCents: 100, seqAtGift: 3, currentSeq: 3, lastDonationCents: 110))
        XCTAssertFalse(Confirmation.isConfirmed(givenCents: 100, seqAtGift: 3, currentSeq: 4, lastDonationCents: 200))
        XCTAssertFalse(Confirmation.isConfirmed(givenCents: 100, seqAtGift: -1, currentSeq: 4, lastDonationCents: 100))
        XCTAssertFalse(Confirmation.isConfirmed(givenCents: 100, seqAtGift: 3, currentSeq: nil, lastDonationCents: nil))
    }

    func testAvatarIndexMatchesJavaHashCode() {
        // Valeurs de référence : Math.floorMod("…".hashCode(), 4) en Java.
        XCTAssertEqual(Avatar.index(forId: ""), 0)
        XCTAssertEqual(Avatar.index(forId: "a"), 1)          // 97
        XCTAssertEqual(Avatar.index(forId: "ab"), 1)         // 3105
        XCTAssertEqual(Avatar.index(forId: "demo-1"), 3)     // -1335421241
        XCTAssertEqual(Avatar.index(forId: "polygenelubricants"), 0) // Integer.MIN_VALUE
        for id in ["x9F2", "é", "zzzzzzzzzzzz", "A1b2C3d4"] {
            XCTAssertTrue((0..<Avatar.variants).contains(Avatar.index(forId: id)))
        }
    }

    func testReportMailto() {
        let link = Moderation.reportMailto(name: "Jo & Léa", id: "ab12", date: "02/12/2026 10:00")
        XCTAssertTrue(link.hasPrefix("mailto:contact@airgive.fr?subject=Signalement%20AirGive&body="))
        XCTAssertTrue(link.contains("Jo%20%26%20L%C3%A9a"))
        XCTAssertTrue(link.contains("ab12"))
        XCTAssertFalse(link.contains(" "))
        XCTAssertNotNil(URL(string: link))
    }

    func testShortBeaconTagMatchesJavaCrc32() {
        // Valeur de référence du CRC-32 standard, celui de java.util.zip.CRC32.
        XCTAssertEqual(ShortBeacon.tag(ofPayload: Array("123456789".utf8)), 0xCBF4_3926)
        let profile = BeaconProfile(
            id: "abc123", link: "https://pay.lydia.me/l?t=XYZ", name: "Léa", thanks: "Merci",
            donationSeq: 3, lastDonationCents: 100, confirms: true, photoTag: "1a2b"
        )
        // Format Android 0.9.16 et suivantes : 6e champ « hors liste » (ici 0). Valeur calculée avec zlib.crc32.
        XCTAssertEqual(ShortBeacon.tag(ofPayload: BeaconPayload.encode(profile)), 0x1F9E_724D)
    }

    func testShortBeaconDecode() {
        let data = Data([0xFF, 0xFF] + ShortBeacon.encode(tag: 0x90ED_F22F))
        XCTAssertEqual(ShortBeacon.decode(manufacturerData: data), 0x90ED_F22F)
        // Un signal court n'est pas un profil, et un profil n'est pas un signal court.
        XCTAssertNil(BeaconPayload.decode(manufacturerData: data))
        let profile = BeaconProfile(id: "abc123", link: "https://pay.lydia.me/l?t=XYZ", name: "Léa", thanks: "")
        XCTAssertNil(ShortBeacon.decode(manufacturerData: Data([0xFF, 0xFF] + BeaconPayload.encode(profile))))
        XCTAssertNil(ShortBeacon.decode(manufacturerData: Data([0xFF, 0xFF, 0x41, 0x47, 2, 1, 2])))
        XCTAssertNil(ShortBeacon.decode(manufacturerData: Data([0x4C, 0x00, 0x41, 0x47, 2, 1, 2, 3, 4])))
    }
}

final class PeopleMemoryTests: XCTestCase {
    private func seen(_ link: String, listed: Bool = true, near: Bool = true, name: String = "Jo", tag: String = "") -> SeenPerson {
        SeenPerson(link: link, id: "id-" + link, name: name, thanks: "Merci", photoTag: tag, listed: listed, near: near)
    }

    func testCrossedKeepsOnlyNearListedPeopleWithRoundedHour() {
        let now = 1_765_550_000.0
        let list = PeopleMemory.noteCrossed([], seen: [seen("a"), seen("b", near: false), seen("c", listed: false), seen(" ")], now: now)
        XCTAssertEqual(list?.map { $0.link }, ["a"])
        XCTAssertEqual(list?.first?.time, PeopleMemory.roundToHour(now))
        XCTAssertEqual(PeopleMemory.roundToHour(now).truncatingRemainder(dividingBy: 3600), 0)
        // Rien de nouveau dans la même heure : pas d'écriture.
        XCTAssertNil(PeopleMemory.noteCrossed(list!, seen: [seen("a")], now: now + 60))
    }

    func testRefusalRemovesSomeoneAlreadyCrossed() {
        let kept = [KnownPerson(link: "a", id: "id-a", name: "Jo", thanks: "Merci", photoTag: "", time: 0)]
        XCTAssertEqual(PeopleMemory.noteCrossed(kept, seen: [seen("a", listed: false)], now: 10), [])
    }

    func testCrossedExpireAfter48Hours() {
        let now = 1_765_550_000.0
        let old = KnownPerson(link: "a", id: "a", name: "A", thanks: "", photoTag: "", time: now - 48 * 3600 - 1)
        let recent = KnownPerson(link: "b", id: "b", name: "B", thanks: "", photoTag: "", time: now - 30 * 3600)
        let newest = KnownPerson(link: "c", id: "c", name: "C", thanks: "", photoTag: "", time: now)
        XCTAssertEqual(PeopleMemory.fresh([old, recent, newest], now: now).map { $0.link }, ["c", "b"])
    }

    func testFavoritesFollowNameAndPhotoChanges() {
        let fav = KnownPerson(link: "a", id: "old", name: "Jo", thanks: "", photoTag: "t1", time: 0)
        let updated = PeopleMemory.refreshFavorites([fav], seen: [seen("a", name: "Joëlle")])
        XCTAssertEqual(updated?.first?.name, "Joëlle")
        XCTAssertEqual(updated?.first?.photoTag, "t1", "photo gardée si la personne n'en annonce plus")
        XCTAssertNil(PeopleMemory.refreshFavorites([fav], seen: [seen("b")]))
    }

    func testMomentIsVague() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Europe/Paris")!
        func at(_ day: Int, _ hour: Int) -> Date {
            cal.date(from: DateComponents(year: 2026, month: 12, day: day, hour: hour, minute: 30))!
        }
        let now = at(12, 20)
        XCTAssertEqual(PeopleMemory.moment(of: at(12, 3), now: now, calendar: cal), 0)
        XCTAssertEqual(PeopleMemory.moment(of: at(12, 9), now: now, calendar: cal), 1)
        XCTAssertEqual(PeopleMemory.moment(of: at(12, 14), now: now, calendar: cal), 2)
        XCTAssertEqual(PeopleMemory.moment(of: at(12, 19), now: now, calendar: cal), 3)
        XCTAssertEqual(PeopleMemory.moment(of: at(11, 21), now: now, calendar: cal), 4)
        XCTAssertEqual(PeopleMemory.moment(of: at(11, 13), now: now, calendar: cal), 5)
        XCTAssertEqual(PeopleMemory.moment(of: at(11, 8), now: now, calendar: cal), 6)
        XCTAssertEqual(PeopleMemory.moment(of: at(10, 21), now: now, calendar: cal), 7)
        XCTAssertEqual(PeopleMemory.momentLabels.count, 8)
    }
}
