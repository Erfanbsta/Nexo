import 'package:flutter/material.dart';

class ConnectSlider extends StatefulWidget {
  final bool connected;
  final bool loading;
  final bool disconnecting;
  final VoidCallback onComplete;

  const ConnectSlider({
    super.key,
    required this.connected,
    required this.loading,
    required this.disconnecting,
    required this.onComplete,
  });

  @override
  State<ConnectSlider> createState() => _ConnectSliderState();
}

class _ConnectSliderState extends State<ConnectSlider> {
  double _progress = 0;

  @override
  void didUpdateWidget(covariant ConnectSlider oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.connected != widget.connected ||
        oldWidget.loading != widget.loading ||
        oldWidget.disconnecting != widget.disconnecting) {
      _progress = 0;
    }
  }

  void _complete() {
    if (widget.loading) return;
    setState(() => _progress = 0);
    widget.onComplete();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.connected || widget.disconnecting
        ? const Color(0xFF39D6A2)
        : const Color(0xFF62A5FF);
    final label = widget.disconnecting
        ? 'CLOSING SECURE TUNNEL'
        : widget.loading
            ? 'ESTABLISHING SECURE TUNNEL'
            : widget.connected
                ? 'SLIDE TO DISCONNECT'
                : 'SLIDE TO CONNECT';

    return LayoutBuilder(
      builder: (context, constraints) {
        const knobSize = 48.0;
        final maxProgress = constraints.maxWidth - knobSize - 12;
        return Container(
          height: 66,
          padding: const EdgeInsets.all(8),
          decoration: BoxDecoration(
            color: const Color(0xFF071526).withValues(alpha: 0.72),
            borderRadius: BorderRadius.circular(22),
            border: Border.all(
              color: Colors.white.withValues(alpha: 0.12),
            ),
          ),
          child: Stack(
            alignment: Alignment.center,
            children: [
              Positioned.fill(
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(16),
                  child: Align(
                    alignment: Alignment.centerLeft,
                    child: AnimatedContainer(
                      duration: const Duration(milliseconds: 260),
                      curve: Curves.easeOutCubic,
                      width: _progress + knobSize,
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          colors: [
                            accent.withValues(alpha: 0.22),
                            accent.withValues(alpha: 0.025),
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              Center(
                child: AnimatedSwitcher(
                  duration: const Duration(milliseconds: 220),
                  child: Text(
                    label,
                    key: ValueKey(label),
                    style: TextStyle(
                      color: accent,
                      fontSize: 9,
                      fontWeight: FontWeight.w800,
                      letterSpacing: 1.25,
                    ),
                  ),
                ),
              ),
              Positioned(
                left: 0,
                child: GestureDetector(
                  onHorizontalDragUpdate: (details) {
                    if (widget.loading) return;
                    setState(() {
                      _progress = (_progress + details.delta.dx)
                          .clamp(0.0, maxProgress);
                    });
                  },
                  onHorizontalDragEnd: (_) {
                    if (_progress >= maxProgress * 0.78) {
                      _complete();
                    } else {
                      setState(() => _progress = 0);
                    }
                  },
                  onTap: _complete,
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 180),
                    curve: Curves.easeOutBack,
                    transform: Matrix4.translationValues(_progress, 0, 0),
                    width: knobSize,
                    height: knobSize,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(16),
                      gradient: LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [
                          accent,
                          Color.lerp(accent, const Color(0xFF172A43), 0.22)!,
                        ],
                      ),
                      border: Border.all(
                        color: Colors.white.withValues(alpha: 0.32),
                      ),
                      boxShadow: [
                        BoxShadow(
                          color: accent.withValues(alpha: 0.38),
                          blurRadius: 20,
                          offset: const Offset(0, 6),
                        ),
                      ],
                    ),
                    child: Center(
                      child: widget.loading
                          ? const SizedBox(
                              width: 19,
                              height: 19,
                              child: CircularProgressIndicator(
                                strokeWidth: 2,
                                color: Color(0xFF071526),
                              ),
                            )
                          : Icon(
                              widget.connected
                                  ? Icons.power_settings_new_rounded
                                  : Icons.arrow_forward_rounded,
                              color: const Color(0xFF071526),
                              size: 24,
                            ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}
