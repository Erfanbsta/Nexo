import 'package:flutter/material.dart';

import '../services/scanner_service.dart';
import '../widgets/liquid_glass.dart';
import '../theme/app_colors.dart';

class ScannerScreen extends StatefulWidget {
  const ScannerScreen({super.key});

  @override
  State<ScannerScreen> createState() => _ScannerScreenState();
}

class _ScannerScreenState extends State<ScannerScreen> {
  final ScannerService _scanner = ScannerService();
  final TextEditingController _hostController = TextEditingController();
  final TextEditingController _portController = TextEditingController(text: '443');

  bool _scanning = false;
  String? _scanResult;

  @override
  void dispose() {
    _hostController.dispose();
    _portController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => _buildScanner();

  void _showMessage(String message) {
    if (!mounted) return;

    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(
            message,
            style: const TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.w600,
            ),
          ),
          behavior: SnackBarBehavior.floating,
          backgroundColor: ink,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(15),
          ),
          margin: const EdgeInsets.fromLTRB(16, 0, 16, 15),
        ),
      );
  }

  Widget _panel({
    required Widget child,
    EdgeInsets padding = const EdgeInsets.all(18),
    Color color = surface,
  }) {
    return GlassPanel(
      padding: padding,
      color: color,
      border: Border.all(color: line),
      child: child,
    );
  }

  Widget _sectionLabel(String text) {
    return Text(
      text.toUpperCase(),
      style: const TextStyle(
        color: muted,
        fontSize: 10,
        letterSpacing: 1.5,
        fontWeight: FontWeight.w800,
      ),
    );
  }

  Widget _pageIntro(
    String title,
    String subtitle, {
    IconData? icon,
  }) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 23),
      child: Row(
        children: [
          if (icon != null) ...[
            Container(
              width: 48,
              height: 48,
              decoration: BoxDecoration(
                color: paleBlue,
                borderRadius: BorderRadius.circular(16),
              ),
              child: Icon(icon, color: blue, size: 24),
            ),
            const SizedBox(width: 13),
          ],
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 22,
                    fontWeight: FontWeight.w800,
                    letterSpacing: -0.5,
                  ),
                ),
                const SizedBox(height: 5),
                Text(
                  subtitle,
                  style: const TextStyle(
                    color: muted,
                    fontSize: 11,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _scanServer() async {
    final host = _hostController.text.trim();
    final port = int.tryParse(_portController.text.trim());

    if (host.isEmpty || port == null || port < 1 || port > 65535) {
      _showMessage('Enter a valid host and port.');
      return;
    }

    FocusScope.of(context).unfocus();

    setState(() {
      _scanning = true;
      _scanResult = null;
    });

    try {
      final result = await _scanner.scan(host: host, port: port);

      if (!mounted) return;

      setState(() {
        _scanResult = '''
Host: ${result.host}
Port: ${result.port}
TCP: ${result.tcpReachable ? 'Reachable' : 'Failed'}
TLS: ${result.tlsReachable ? 'Reachable' : 'Failed'}
Time: ${result.elapsed.inMilliseconds} ms
${result.error ?? ''}
''';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _scanResult = 'Scan failed: $e');
    } finally {
      if (mounted) setState(() => _scanning = false);
    }
  }

  Widget _buildScanner() {
    return SingleChildScrollView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(21, 23, 21, 30),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _pageIntro(
            'Server Scanner',
            'Test TCP and TLS connectivity to a host.',
            icon: Icons.radar_rounded,
          ),

          _panel(
            padding: const EdgeInsets.all(19),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _sectionLabel('Target information'),
                const SizedBox(height: 17),

                TextField(
                  controller: _hostController,
                  keyboardType: TextInputType.url,
                  textInputAction: TextInputAction.next,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 13,
                  ),
                  decoration: _inputDecoration(
                    'Host / IP Address',
                    Icons.language_rounded,
                    hint: 'example.com',
                  ),
                ),

                const SizedBox(height: 14),

                TextField(
                  controller: _portController,
                  keyboardType: TextInputType.number,
                  textInputAction: TextInputAction.done,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 13,
                  ),
                  decoration: _inputDecoration(
                    'Port',
                    Icons.numbers_rounded,
                    hint: '443',
                  ),
                  onSubmitted: (_) {
                    if (!_scanning) _scanServer();
                  },
                ),

                const SizedBox(height: 20),

                SizedBox(
                  width: double.infinity,
                  height: 51,
                  child: FilledButton.icon(
                    onPressed: _scanning ? null : _scanServer,
                    icon: _scanning
                        ? const SizedBox(
                            width: 17,
                            height: 17,
                            child: CircularProgressIndicator(
                              color: Colors.white,
                              strokeWidth: 2,
                            ),
                          )
                        : const Icon(Icons.radar_rounded, size: 19),
                    label: Text(
                      _scanning ? 'SCANNING...' : 'START SCAN',
                      style: const TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.w800,
                        letterSpacing: 0.8,
                      ),
                    ),
                    style: FilledButton.styleFrom(
                      backgroundColor: blue,
                      foregroundColor: Colors.white,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(15),
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),

          const SizedBox(height: 22),

          if (_scanning)
            _panel(
              child: const Column(
                children: [
                  CircularProgressIndicator(color: blue),
                  SizedBox(height: 14),
                  Text(
                    'Testing server connectivity...',
                    style: TextStyle(
                      color: ink,
                      fontSize: 12,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  SizedBox(height: 5),
                  Text(
                    'Please wait for the scan to finish.',
                    style: TextStyle(
                      color: muted,
                      fontSize: 10,
                    ),
                  ),
                ],
              ),
            ),

          if (_scanResult != null && !_scanning)
            _buildScanResult(),

          if (_scanResult == null && !_scanning)
            _panel(
              padding: const EdgeInsets.all(18),
              child: const Row(
                children: [
                  Icon(
                    Icons.info_outline_rounded,
                    color: blue,
                    size: 22,
                  ),
                  SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      'Enter a host and port to test its TCP and TLS connectivity.',
                      style: TextStyle(
                        color: muted,
                        fontSize: 11,
                        height: 1.5,
                      ),
                    ),
                  ),
                ],
              ),
            ),

          const SizedBox(height: 20),

          const Center(
            child: Text(
              'TCP / TLS CONNECTIVITY TEST',
              style: TextStyle(
                color: muted,
                fontSize: 9,
                letterSpacing: 1.1,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildScanResult() {
    final tcpReachable = _scanResult!.contains('TCP: Reachable');
    final tlsReachable = _scanResult!.contains('TLS: Reachable');
    final scanPassed = tcpReachable && tlsReachable;

    Widget statusPill(String label, bool passed) {
      final color = passed ? green : const Color(0xFFFF8A8A);
      return Expanded(
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
          decoration: BoxDecoration(
            color: color.withValues(alpha: 0.09),
            borderRadius: BorderRadius.circular(15),
            border: Border.all(color: color.withValues(alpha: 0.24)),
          ),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(
                passed ? Icons.check_circle_rounded : Icons.cancel_rounded,
                color: color,
                size: 15,
              ),
              const SizedBox(width: 7),
              Text(
                label + (passed ? '  OK' : '  FAILED'),
                style: TextStyle(
                  color: color,
                  fontSize: 10,
                  fontWeight: FontWeight.w800,
                  letterSpacing: 0.4,
                ),
              ),
            ],
          ),
        ),
      );
    }

    return _panel(
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: (scanPassed ? green : blue).withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(14),
                ),
                child: Icon(
                  scanPassed ? Icons.verified_rounded : Icons.fact_check_outlined,
                  color: scanPassed ? green : blue,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Diagnostic report',
                      style: TextStyle(
                        color: ink,
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      scanPassed ? 'Secure endpoint is reachable' : 'One or more checks failed',
                      style: TextStyle(
                        color: scanPassed ? green : muted,
                        fontSize: 10,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: 'Clear results',
                onPressed: () => setState(() => _scanResult = null),
                icon: const Icon(Icons.close_rounded, color: muted, size: 20),
              ),
            ],
          ),
          const SizedBox(height: 15),
          Row(
            children: [
              statusPill('TCP', tcpReachable),
              const SizedBox(width: 9),
              statusPill('TLS', tlsReachable),
            ],
          ),
          const SizedBox(height: 15),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(14),
            decoration: BoxDecoration(
              color: bg.withValues(alpha: 0.68),
              borderRadius: BorderRadius.circular(15),
              border: Border.all(color: line),
            ),
            child: SelectableText(
              _scanResult!,
              style: const TextStyle(
                color: muted,
                fontSize: 11,
                height: 1.85,
                fontFamily: 'monospace',
              ),
            ),
          ),
        ],
      ),
    );
  }

  InputDecoration _inputDecoration(
    String label,
    IconData icon, {
    String? hint,
  }) {
    return InputDecoration(
      labelText: label,
      hintText: hint,
      labelStyle: const TextStyle(
        color: muted,
        fontSize: 12,
      ),
      hintStyle: const TextStyle(
        color: Color(0xFFB4BECC),
        fontSize: 12,
      ),
      prefixIcon: Icon(icon, color: blue, size: 20),
      filled: true,
      fillColor: bg,
      contentPadding: const EdgeInsets.symmetric(
        horizontal: 14,
        vertical: 16,
      ),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(15),
        borderSide: BorderSide.none,
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(15),
        borderSide: const BorderSide(color: line),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(15),
        borderSide: const BorderSide(
          color: blue,
          width: 1.2,
        ),
      ),
    );
  }
}
