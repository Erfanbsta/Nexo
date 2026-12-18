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
    this.color = Colors.white,
    this.radius = 26,
    this.blur = 0,
    this.border,
  });

  @override
  Widget build(BuildContext context) => SizedBox(
        width: double.infinity,
        child: DecoratedBox(
          decoration: BoxDecoration(
            color: color,
            borderRadius: BorderRadius.circular(radius),
            border: border ?? Border.all(color: const Color(0xFFDCE5F0)),
          ),
          child: Padding(
            padding: padding,
            child: Material(
              color: Colors.transparent,
              child: child,
            ),
          ),
        ),
      );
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
  );

  @override
  void initState() {
    super.initState();
    _syncAnimation();
  }

  @override
  void didUpdateWidget(covariant ConnectionOrb oldWidget) {
    super.didUpdateWidget(oldWidget);
    _syncAnimation();
  }

  void _syncAnimation() {
    if (widget.connecting || widget.disconnecting) {
      if (!_controller.isAnimating) _controller.repeat();
    } else {
      _controller.stop();
      _controller.value = 0;
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.connected || widget.disconnecting
        ? const Color(0xFF20B88A)
        : const Color(0xFF1877F2);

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
              if (widget.connecting || widget.disconnecting)
                Opacity(
                  opacity: (1 - pulse) * 0.22,
                  child: Transform.scale(
                    scale: 0.78 + pulse * 0.28,
                    child: Container(
                      width: 142,
                      height: 142,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        border: Border.all(color: accent.withValues(alpha: 0.4)),
                      ),
                    ),
                  ),
                ),
              Container(
                width: 132,
                height: 132,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: const Color(0xFFF0F6FF),
                  border: Border.all(color: accent.withValues(alpha: 0.45), width: 1.5),
                ),
                child: Center(
                  child: Container(
                    width: 100,
                    height: 100,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: Colors.white,
                      border: Border.all(color: const Color(0xFFDCE5F0)),
                    ),
                    child: widget.connecting
                        ? Padding(
                            padding: const EdgeInsets.all(34),
                            child: CircularProgressIndicator(strokeWidth: 2.5, color: accent),
                          )
                        : Icon(Icons.wifi_rounded, size: 48, color: accent),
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
