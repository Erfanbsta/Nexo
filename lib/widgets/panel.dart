import 'package:flutter/material.dart';

import '../theme/nexo_design.dart';

class Panel extends StatelessWidget {
  final Widget child;
  final EdgeInsetsGeometry padding;
  final Color? color;
  final double radius;
  final Border? border;

  const Panel({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(16),
    this.color,
    this.radius = NexoDesign.radiusLarge,
    this.border,
  });

  @override
  Widget build(BuildContext context) => SizedBox(
        width: double.infinity,
        child: DecoratedBox(
          decoration: BoxDecoration(
            color: color ?? context.nexoColors.surface,
            borderRadius: BorderRadius.circular(radius),
            border: border ?? Border.all(color: context.nexoColors.separator),
          ),
          child: Padding(
            padding: padding,
            child: Material(color: Colors.transparent, child: child),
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
    duration: const Duration(milliseconds: 2400),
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
        ? context.nexoColors.success
        : context.nexoColors.accent;

    return SizedBox(
      width: 176,
      height: 176,
      child: AnimatedBuilder(
        animation: _controller,
        builder: (context, _) {
          final pulse = _controller.value;
          return Stack(
            alignment: Alignment.center,
            children: [
              if (widget.connecting || widget.disconnecting)
                Opacity(
                  opacity: (1 - pulse) * .18,
                  child: Transform.scale(
                    scale: .82 + pulse * .22,
                    child: Container(
                      width: 142,
                      height: 142,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        border: Border.all(color: accent.withValues(alpha: .35)),
                      ),
                    ),
                  ),
                ),
              Container(
                width: 128,
                height: 128,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: context.nexoColors.selectedSurface,
                  border: Border.all(color: accent.withValues(alpha: .35), width: 1.5),
                ),
                child: Center(
                  child: Container(
                    width: 96,
                    height: 96,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: context.nexoColors.surface,
                      border: Border.all(color: context.nexoColors.separator),
                    ),
                    child: widget.connecting || widget.disconnecting
                        ? Padding(
                            padding: const EdgeInsets.all(32),
                            child: CircularProgressIndicator(strokeWidth: 2.4, color: accent),
                          )
                        : Icon(Icons.power_settings_new_rounded, size: 42, color: accent),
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
