import 'package:flutter/material.dart';

class NexoLogo extends StatelessWidget {
  final double size;

  const NexoLogo({
    super.key,
    this.size = 54,
  });

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: size,
      height: size,
      child: CustomPaint(
        painter: _NexoLogoPainter(),
      ),
    );
  }
}

class _NexoLogoPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / 64, size.height / 64);

    final logoPaint = Paint()
      ..shader = const LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [
          Color(0xFF24C7E8),
          Color(0xFF1685F7),
          Color(0xFF174FE3),
        ],
      ).createShader(const Rect.fromLTWH(12, 10, 42, 46))
      ..style = PaintingStyle.stroke
      ..strokeWidth = 8.5
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    // Minimal, flowing N mark inspired by the selected Nexo concept.
    final letterN = Path()
      ..moveTo(20, 46)
      ..lineTo(20, 18)
      ..quadraticBezierTo(20, 14, 24, 18)
      ..lineTo(44, 46)
      ..quadraticBezierTo(48, 50, 48, 44)
      ..lineTo(48, 18);

    canvas.drawPath(letterN, logoPaint);
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
