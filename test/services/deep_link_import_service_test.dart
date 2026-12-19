import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/deep_link_import_service.dart';

void main() {
  group('DeepLinkImportQueue', () {
    test('preserves FIFO order and removes the next pending link', () {
      final queue = DeepLinkImportQueue();
      expect(queue.enqueue('vless://first'), isTrue);
      expect(queue.enqueue('vmess://second'), isTrue);
      expect(queue.removeNext(), 'vless://first');
      expect(queue.removeNext(), 'vmess://second');
      expect(queue.removeNext(), isNull);
    });

    test('suppresses duplicates and rejects overflow at five pending links', () {
      final queue = DeepLinkImportQueue();
      for (var i = 0; i < 5; i++) {
        expect(queue.enqueue('vless://server$i'), isTrue);
      }
      expect(queue.enqueue('vless://server0'), isFalse);
      expect(queue.enqueue('vless://overflow'), isFalse);
      expect(queue.length, 5);
      expect(queue.removeNext(), 'vless://server0');
      expect(queue.enqueue('vless://overflow'), isTrue);
      expect(queue.length, 5);
    });
  });
  group('DeepLinkImportService.isConfigurationLinkCandidate', () {
    test('accepts supported and unsupported URI-shaped links for feedback', () {
      expect(\n        DeepLinkImportService.isConfigurationLinkCandidate('vless://host:443'),\n        isTrue,\n      );
      expect(\n        DeepLinkImportService.isConfigurationLinkCandidate('tuic://host:443'),\n        isTrue,\n      );
      expect(\n        DeepLinkImportService.isConfigurationLinkCandidate('https://example.com/sub'),\n        isTrue,\n      );
    });

    test('rejects malformed, whitespace and oversized candidates', () {
      expect(\n        DeepLinkImportService.isConfigurationLinkCandidate('not a link'),\n        isFalse,\n      );
      expect(\n        DeepLinkImportService.isConfigurationLinkCandidate('vless://user name@host'),\n        isFalse,\n      );
      expect(
        DeepLinkImportService.isConfigurationLinkCandidate('vless://${List<String>.filled(2 * 1024 * 1024, 'x').join()}'),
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
