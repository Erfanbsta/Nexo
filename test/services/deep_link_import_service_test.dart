import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/deep_link_import_service.dart';

void main() {
  group('DeepLinkImportService.isConfigurationLinkCandidate', () {
    test('accepts supported and unsupported URI-shaped links for feedback', () {
      expect(DeepLinkImportService.isConfigurationLinkCandidate('vless://host:443'), isTrue);
      expect(DeepLinkImportService.isConfigurationLinkCandidate('tuic://host:443'), isTrue);
      expect(DeepLinkImportService.isConfigurationLinkCandidate('https://example.com/sub'), isTrue);
    });

    test('rejects malformed, whitespace and oversized candidates', () {
      expect(DeepLinkImportService.isConfigurationLinkCandidate('not a link'), isFalse);
      expect(DeepLinkImportService.isConfigurationLinkCandidate('vless://user name@host'), isFalse);
      expect(
        DeepLinkImportService.isConfigurationLinkCandidate('vless://' + List<String>.filled(2 * 1024 * 1024, 'x').join()),
        isFalse,
      );
    });
  });

  group('DeepLinkImportService.isSupportedLink', () {
    test('accepts supported share-link schemes case-insensitively', () {
      for (final link in [
        'vless://id@example.com:443',
        'VMESS://base64payload',
        'trojan://secret@example.com:443',
        'ss://encoded@example.com:8388',
        'socks://user:pass@example.com:1080',
        'hysteria2://secret@example.com:443',
        'hy2://secret@example.com:443',
      ]) {
        expect(DeepLinkImportService.isSupportedLink(link), isTrue, reason: link);
      }
    });

    test('rejects unsupported, empty, oversized and whitespace input', () {
      expect(DeepLinkImportService.isSupportedLink(''), isFalse);
      expect(DeepLinkImportService.isSupportedLink('https://example.com/sub'), isFalse);
      expect(DeepLinkImportService.isSupportedLink('tuic://secret@example.com:443'), isFalse);
      expect(DeepLinkImportService.isSupportedLink('vless://id @example.com:443'), isFalse);
      expect(
        DeepLinkImportService.isSupportedLink('vless://' + List<String>.filled(2 * 1024 * 1024, 'a').join()),
        isFalse,
      );
    });
  });
}
