import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:nexo_vpn/services/vpn_connection_controller.dart';
import 'package:nexo_vpn/services/vpn_service.dart';

class FakeConnectionPort extends VpnService {
  @override
  void dispose() {}

  void emit() => notifyListeners();
}

void main() {
  test('forwards service changes while alive and detaches after disposal', () {
    final service = FakeConnectionPort();
    final controller = VpnConnectionController(service: service);
    var notifications = 0;
    controller.addListener(() => notifications++);

    service.emit();
    expect(notifications, 1);

    controller.dispose();
    service.emit();
    expect(notifications, 1);
  });
}
