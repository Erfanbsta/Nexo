import 'dart:ui' as ui;

import 'package:flutter/material.dart';

class GlassPanel extends StatelessWidget {
  final Widget child;
  final EdgeInsetsGeometry padding;
  final Color color;
  final double radius;
  final double blur;
  final Border? border;

  const GlassPanel({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(18),
    this.color = const Color(0xB8172A43),
    this.radius = 26,
    this.blur = 18,
    this.border,
  });

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: double.infinity,
      child: ClipRRect(
        borderRadius: BorderRadius.circular(radius),
        child: BackdropFilter(
        filter: ui.ImageFilter.blur(sigmaX: blur, sigmaY: blur),
        child: DecoratedBox(
          decoration: BoxDecoration(
            color: color,
            borderRadius: BorderRadius.circular(radius),
            border: border ?? Border.all(
              color: Colors.white.withValues(alpha: 0.11),
              width: 1,
            ),
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: [
                Colors.white.withValues(alpha: 0.075),
                Colors.white.withValues(alpha: 0.018),
              ],
            ),
            boxShadow: [
              BoxShadow(
                color: const Color(0xFF020812).withValues(alpha: 0.22),
                blurRadius: 28,
                offset: const Offset(0, 12),
              ),
            ],
          ),
            child: Padding(padding: padding, child: child),
          ),
        ),
      ),
    );
  }
}

class ConnectionOrb extends StatefulWidget {
  final bool connected;
  final bool connecting;
  final bool disconnecting;

  const ConnectionOrb({
    super.key,
    required this.connected,
    required this.connecting,
    required this.disconnecting,
  });

  @override
  State<ConnectionOrb> createState() => _ConnectionOrbState();
}

class _ConnectionOrbState extends State<ConnectionOrb>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 2600),
  )..repeat();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.connected || widget.disconnecting
        ? const Color(0xFF39D6A2)
        : const Color(0xFF62A5FF);

    return SizedBox(
      width: 190,
      height: 190,
      child: AnimatedBuilder(
        animation: _controller,
        builder: (context, _) {
          final pulse = _controller.value;
          return Stack(
            alignment: Alignment.center,
            children: [
              for (var i = 0; i < 3; i++)
                Opacity(
                  opacity: (1 - ((pulse + i / 3) % 1)) * 0.28,
                  child: Transform.scale(
                    scale: 0.72 + (((pulse + i / 3) % 1) * 0.42),
                    child: Container(
                      width: 142,
                      height: 142,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        border: Border.all(
                          color: accent.withValues(alpha: 0.55),
                          width: 1.2,
                        ),
                      ),
                    ),
                  ),
                ),
              Container(
                width: 132,
                height: 132,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  gradient: RadialGradient(
                    colors: [
                      accent.withValues(alpha: 0.28),
                      accent.withValues(alpha: 0.08),
                      const Color(0xFF13263F).withValues(alpha: 0.9),
                    ],
                    stops: const [0, 0.58, 1],
                  ),
                  border: Border.all(
                    color: accent.withValues(alpha: 0.52),
                    width: 1.3,
                  ),
                  boxShadow: [
                    BoxShadow(
                      color: accent.withValues(alpha: 0.23),
                      blurRadius: 34,
                      spreadRadius: 3,
                    ),
                    const BoxShadow(
                      color: Color(0x66000000),
                      blurRadius: 24,
                      offset: Offset(0, 12),
                    ),
                  ],
                ),
                child: Center(
                  child: Container(
                    width: 100,
                    height: 100,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: const Color(0xFF172A43).withValues(alpha: 0.82),
                      border: Border.all(
                        color: Colors.white.withValues(alpha: 0.13),
                      ),
                    ),
                    child: widget.connecting
                        ? Padding(
                            padding: const EdgeInsets.all(34),
                            child: CircularProgressIndicator(
                              strokeWidth: 2.5,
                              color: accent,
                            ),
                          )
                        : Icon(
                            Icons.shield_rounded,
                            size: 52,
                            color: accent,
                          ),
                  ),
                ),
              ),
              Positioned(
                top: 24,
                right: 25,
                child: Container(
                  width: 9,
                  height: 9,
                  decoration: BoxDecoration(
                    color: Colors.white.withValues(alpha: 0.9),
                    shape: BoxShape.circle,
                    boxShadow: [
                      BoxShadow(
                        color: accent.withValues(alpha: 0.8),
                        blurRadius: 12,
                      ),
                    ],
                  ),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}
