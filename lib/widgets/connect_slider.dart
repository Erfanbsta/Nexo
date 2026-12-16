
import 'package:flutter/material.dart';

class ConnectSlider extends StatefulWidget {
  final bool connected;
  final bool loading;
  final VoidCallback onComplete;

  const ConnectSlider({
    super.key,
    required this.connected,
    required this.loading,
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
        oldWidget.loading != widget.loading) {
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
    final color = widget.connected
        ? const Color(0xFF20B58A)
        : const Color(0xFF477CE8);

    final label = widget.loading
        ? 'PLEASE WAIT'
        : widget.connected
            ? 'SLIDE TO DISCONNECT'
            : 'SLIDE TO CONNECT';

    return LayoutBuilder(
      builder: (context, constraints) {
        const knobSize = 46.0;
        final maxProgress = constraints.maxWidth - knobSize - 12;

        return Container(
          height: 60,
          padding: const EdgeInsets.all(7),
          decoration: BoxDecoration(
            color: const Color(0xFFF0F4FA),
            borderRadius: BorderRadius.circular(19),
            border: Border.all(color: const Color(0xFFE3EAF4)),
          ),
          child: Stack(
            alignment: Alignment.center,
            children: [
              Center(
                child: Text(
                  label,
                  style: TextStyle(
                    color: color,
                    fontSize: 10,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.5,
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
                    if (_progress >= maxProgress * 0.82) {
                      _complete();
                    } else {
                      setState(() => _progress = 0);
                    }
                  },
                  onTap: _complete,
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 120),
                    transform: Matrix4.translationValues(
                      _progress,
                      0,
                      0,
                    ),
                    width: knobSize,
                    height: knobSize,
                    decoration: BoxDecoration(
                      color: color,
                      borderRadius: BorderRadius.circular(14),
                      boxShadow: [
                        BoxShadow(
                          color: color.withValues(alpha: 0.25),
                          blurRadius: 12,
                          offset: const Offset(0, 4),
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
                                color: Colors.white,
                              ),
                            )
                          : Icon(
                              widget.connected
                                  ? Icons.power_settings_new_rounded
                                  : Icons.arrow_forward_rounded,
                              color: Colors.white,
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
