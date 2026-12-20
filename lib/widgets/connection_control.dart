import 'package:flutter/material.dart';

import '../theme/nexo_design.dart';

/// Minimal, tactile connection control with a restrained animated halo.
class ConnectionControl extends StatefulWidget {
  const ConnectionControl({
    super.key,
    required this.connected,
    required this.connecting,
    this.reduceMotion = false,
    required this.enabled,
    required this.onPressed,
  });

  final bool connected;
  final bool connecting;
  final bool reduceMotion;
  final bool enabled;
  final VoidCallback onPressed;

  @override
  State<ConnectionControl> createState() => _ConnectionControlState();
}

class _ConnectionControlState extends State<ConnectionControl>
    with SingleTickerProviderStateMixin {
  late final AnimationController _pulse = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 2200),
  );

  @override
  void initState() {
    super.initState();
    if (widget.connecting && !widget.reduceMotion) {
      _pulse.repeat();
    }
  }

  @override
  void didUpdateWidget(covariant ConnectionControl oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.connecting && !oldWidget.connecting && !widget.reduceMotion) {
      _pulse.repeat();
    } else if ((!widget.connecting || widget.reduceMotion) && oldWidget.connecting) {
      _pulse
        ..stop()
        ..value = 0;
    }
  }

  @override
  void dispose() {
    _pulse.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final active = widget.connected;
    final accent = active ? context.nexoColors.success : context.nexoColors.accent;

    return Semantics(
      button: true,
      label: widget.connecting
          ? 'VPN connection in progress'
          : active
              ? 'Disconnect VPN'
              : 'Connect VPN',
      enabled: widget.enabled,
      onTap: widget.enabled ? widget.onPressed : null,
      child: ExcludeSemantics(
        child: AnimatedBuilder(
          key: const ValueKey('connection-halo-animation'),
          animation: _pulse,
          builder: (context, child) {
            final phase = _pulse.value;
            return GestureDetector(
              onTap: widget.enabled ? widget.onPressed : null,
              behavior: HitTestBehavior.opaque,
              child: SizedBox(
                width: 164,
                height: 164,
                child: Stack(
                  alignment: Alignment.center,
                  children: [
                    Transform.scale(
                      scale: 1 + phase * .16,
                      child: Container(
                        width: 126,
                        height: 126,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          border: Border.all(
                            color: accent.withValues(alpha: (1 - phase) * .10),
                            width: 1.5,
                          ),
                        ),
                      ),
                    ),
                    AnimatedContainer(
                      duration: widget.reduceMotion ? Duration.zero : NexoDesign.motionSlow,
                      curve: NexoDesign.curve,
                      width: 116,
                      height: 116,
                      decoration: BoxDecoration(
                        color: Colors.white,
                        shape: BoxShape.circle,
                        border: Border.all(
                          color: accent.withValues(alpha: .22),
                        ),
                        boxShadow: [
                          BoxShadow(
                            color: accent.withValues(alpha: .10),
                            blurRadius: 28,
                            spreadRadius: 2,
                            offset: const Offset(0, 8),
                          ),
                          const BoxShadow(
                            color: Color(0x12000000),
                            blurRadius: 16,
                            offset: Offset(0, 5),
                          ),
                        ],
                      ),
                      child: Center(
                        child: AnimatedContainer(
                          duration: widget.reduceMotion ? Duration.zero : NexoDesign.motionStandard,
                          width: 82,
                          height: 82,
                          decoration: BoxDecoration(
                            color: context.nexoColors.selectedSurface,
                            shape: BoxShape.circle,
                            border: Border.all(color: accent.withValues(alpha: .08)),
                          ),
                          child: Center(
                            child: AnimatedSwitcher(
                              duration: widget.reduceMotion ? Duration.zero : NexoDesign.motionFast,
                              switchInCurve: Curves.easeOutBack,
                              child: Icon(
                                widget.connecting
                                    ? Icons.more_horiz_rounded
                                    : Icons.power_settings_new_rounded,
                                key: ValueKey('${widget.connecting}-$active'),
                                color: accent,
                                size: 39,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}
